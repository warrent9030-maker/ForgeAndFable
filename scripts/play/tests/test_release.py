import importlib.util
import os
from pathlib import Path
import tempfile
import unittest
import zipfile
from types import SimpleNamespace
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('release', Path(__file__).parents[1] / 'release.py')
r = importlib.util.module_from_spec(spec)
spec.loader.exec_module(r)

class SafetyTests(unittest.TestCase):
    def test_track_rejects_reserved_missing_and_nonempty(self):
        for track, tracks in [('production', [{'track':'production'}]), ('beta', [{'track':'beta'}]),
                              ('closed', []), ('closed', [{'track':'closed', 'releases':[{'status':'draft'}]}]),
                              ('../closed', [])]:
            with self.subTest(track=track), self.assertRaises(ValueError):
                r.validate_track(tracks, track)
        r.validate_track([{'track':'closed'}], 'closed')

    def test_version_all_sources_and_limit(self):
        tracks = [{'releases':[{'versionCodes':['41']}]}]
        for value in ('0', '-1', '1.0', '42', '2100000001'):
            with self.subTest(value=value), self.assertRaises(ValueError):
                r.validate_version(value, '42', tracks, [{'versionCode':40}], [{'versionCode':39}])
        self.assertEqual(43, r.validate_version('43', '42', tracks, [], []))
        with self.assertRaises(ValueError):
            r.validate_version('43', '', [], [], [])

    def test_missing_configuration_does_not_contact_play(self):
        with patch.dict(os.environ, {}, clear=True), patch.object(r, 'request') as api:
            with self.assertRaises(ValueError):r.publish(call=api)
            api.assert_not_called()

    def test_commit_guard_and_cleanup_on_review_error(self):
        self.exercise(fail_commit=True)

    def test_draft_only(self):
        self.exercise(fail_commit=False)

    def test_signature_failure_prevents_upload(self):
        self.exercise(fail_signature=True)

    def test_uploaded_version_mismatch_prevents_commit(self):
        self.exercise(fail_upload_version=True)

    def exercise(self, fail_commit=False, fail_signature=False, fail_upload_version=False):
        calls=[]
        def api(url, token, method='GET', data=None, content_type=None):
            calls.append((url,method,data))
            if url.endswith('/edits'): return {'id':'own-edit'}
            if url.endswith('/tracks'):
                return {'tracks':[{'track':'closed-custom'}, {'track':'production','releases':[{'versionCodes':['7']}]}]}
            if url.endswith('/bundles') and method=='GET': return {'bundles':[{'versionCode':8}]}
            if url.endswith('/apks'): return {'apks':[]}
            if 'uploadType=media' in url: return {'versionCode':9 if fail_upload_version else 10}
            if ':commit?' in url and fail_commit: raise RuntimeError('in review')
            return {}
        def verify(*args):
            if fail_signature: raise ValueError('unsigned')
        with tempfile.TemporaryDirectory() as tmp:
            old=os.getcwd()
            os.chdir(tmp)
            try:
                Path('key').write_bytes(b'fake')
                aab=Path('app/build/outputs/bundle/release/app-release.aab')
                aab.parent.mkdir(parents=True)
                aab.write_bytes(b'fake')
                values={'PLAY_CLOSED_TRACK':'closed-custom','VERSION_CODE':'10','PLAY_VERSION_CODE_FLOOR':'9',
                        'PLAY_UPLOAD_CERT_SHA256':'A'*64,'PLAY_TOKEN':'fake','FORGE_RELEASE_STORE_FILE':'key',
                        'FORGE_RELEASE_STORE_PASSWORD':'fake','FORGE_RELEASE_KEY_ALIAS':'fake','FORGE_RELEASE_KEY_PASSWORD':'fake'}
                with patch.dict(os.environ, values, clear=True), patch.object(r, 'gate'), patch('builtins.print'):
                    if fail_commit or fail_signature or fail_upload_version:
                        with self.assertRaises((RuntimeError,ValueError)):
                            r.publish(api, lambda code:self.assertEqual(code,10), verify)
                    else: r.publish(api, lambda code:self.assertEqual(code,10), verify)
            finally: os.chdir(old)
        commits=[c for c in calls if ':commit?' in c[0]]
        if fail_upload_version:
            self.assertFalse(commits)
        elif fail_signature:
            self.assertFalse(commits)
            self.assertFalse(any('uploadType' in c[0] for c in calls))
        else:
            self.assertEqual(len(commits),1)
            self.assertIn('changesInReviewBehavior=ERROR_IF_IN_REVIEW', commits[0][0])
            self.assertIn('changesNotSentForReview=true', commits[0][0])
            put=next(c for c in calls if c[1]=='PUT')
            self.assertTrue(put[0].endswith('/tracks/closed-custom'))
            self.assertEqual(put[2]['releases'][0]['status'],'draft')
        self.assertEqual(any(c[1]=='DELETE' for c in calls), fail_commit or fail_signature or fail_upload_version)

    def test_real_verifier_rejects_unsigned_incomplete_wrong_certificate(self):
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/'test.aab'
            with zipfile.ZipFile(path,'w') as z:
                z.writestr('base/manifest/AndroidManifest.xml',b'fake')
            for output, certificate in [('jar is unsigned.', 'A'*64),
                    ('jar verified. contains unsigned entries', 'A'*64),
                    ('jar verified.', 'B'*64)]:
                with self.subTest(output=output), patch.object(r.subprocess,'run',
                        return_value=SimpleNamespace(stdout=output)), patch.object(r.subprocess,'check_output',
                        return_value='SHA256: '+certificate), self.assertRaises(ValueError):
                    r.verify_bundle(path,'A'*64)
            with patch.object(r.subprocess,'run',return_value=SimpleNamespace(stdout='jar verified.')), \
                    patch.object(r.subprocess,'check_output',return_value='SHA256: '+'A'*64):
                r.verify_bundle(path,'A'*64)

    def test_approval_checks_fail_closed(self):
        sha='a'*40
        values={'APPROVED_SHA':sha,'PLAY_APPROVED_SHA':sha,'GITHUB_REPOSITORY':r.REPO,
                'GITHUB_REF':'refs/heads/main','GITHUB_SHA':sha,'GH_TOKEN':'fake'}
        def get(url, token):
            if '/git/ref/' in url:return {'object':{'sha':sha}}
            return {'workflow_runs':[{'head_sha':sha,'head_branch':'main','event':'push',
                'run_number':1,'run_attempt':1,'status':'completed','conclusion':'success'}]}
        with patch.dict(os.environ,values,clear=True), patch.object(r.subprocess,'check_output',return_value=sha):
            r.gate(get)
            def failed(url, token):
                result=get(url,token)
                if 'workflow_runs' in result:
                    result['workflow_runs'][0]['conclusion']='failure'
                return result
            with self.assertRaises(ValueError):r.gate(failed)
            def absent(url, token):
                return {'workflow_runs':[]} if '/runs?' in url else get(url,token)
            with self.assertRaises(ValueError):r.gate(absent)
            os.environ['PLAY_APPROVED_SHA']='b'*40
            with self.assertRaises(ValueError):r.gate(get)
            os.environ['PLAY_APPROVED_SHA']=sha
            os.environ['GITHUB_REF']='refs/heads/feature'
            with self.assertRaises(ValueError):r.gate(get)

if __name__=='__main__': unittest.main()
