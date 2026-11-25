"""Fail-closed manual Play draft uploader; stdlib only. Never print API bodies/tokens."""
import copy
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

PACKAGE = 'com.forgeandfable'
REPO = 'warrent9030-maker/ForgeAndFable'
API = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/' + PACKAGE


def require(condition, message):
    if not condition:
        raise ValueError(message)


def env(name):
    value = os.environ.get(name, '').strip()
    require(value, 'Missing configuration: ' + name)
    return value


def request(url, token, method='GET', data=None, content_type='application/json'):
    body = None if data is None else (data if isinstance(data, bytes) else json.dumps(data).encode())
    req = urllib.request.Request(url, data=body, method=method,
                                 headers={'Authorization': 'Bearer ' + token, 'Content-Type': content_type})
    try:
        with urllib.request.urlopen(req, timeout=180) as response:
            raw = response.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as error:
        # No response bodies: may contain sensitive data. Never retry a commit.
        raise RuntimeError(f'API {method} failed with HTTP {error.code}; stop and inspect in Console') from None


def gate(get=request):
    sha = env('APPROVED_SHA')
    require(re.fullmatch(r'[0-9a-f]{40}', sha), 'Approved SHA must be a full lowercase commit SHA')
    require(os.environ.get('GITHUB_REPOSITORY') == REPO, 'Wrong repository')
    require(os.environ.get('GITHUB_REF') == 'refs/heads/main', 'Dispatch must use main')
    require(env('GITHUB_SHA') == sha, 'Dispatch workflow must be the approved main commit')
    require(env('PLAY_APPROVED_SHA') == sha, 'Commit lacks independent repository-variable approval')
    token = env('GH_TOKEN')
    root = 'https://api.github.com/repos/' + REPO
    require(get(root + '/git/ref/heads/main', token)['object']['sha'] == sha, 'Approved commit must be current main')
    require(subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip() == sha, 'Checkout differs from approval')
    # Select latest push run for each trusted workflow; no PR or manual substitutes.
    for workflow in ('build.yml', 'semgrep.yml'):
        runs = get(root + '/actions/workflows/' + workflow + '/runs?' + urllib.parse.urlencode(
            {'head_sha': sha, 'branch': 'main', 'event': 'push', 'per_page': 100}), token)['workflow_runs']
        require(runs, 'Missing main push checks: ' + workflow)
        latest = max(runs, key=lambda r: (r['run_number'], r['run_attempt']))
        require(latest['head_sha'] == sha and latest['head_branch'] == 'main' and
                latest['event'] == 'push' and latest['status'] == 'completed' and
                latest['conclusion'] == 'success', 'Checks not successful: ' + workflow)


def validate_track(tracks, target):
    require(re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_-]{0,99}', target), 'Invalid track ID')
    require(target.lower() not in ('production', 'internal', 'qa', 'alpha', 'beta'), 'Use explicitly configured custom closed track')
    require(sum(t.get('track') == target for t in tracks) == 1, 'Configured closed track does not exist')
    track = next(t for t in tracks if t.get('track') == target)
    releases = track.get('releases', [])
    require(isinstance(releases, list), 'Invalid track releases')
    for release in releases:
        require(isinstance(release, dict) and release.get('status') in ('completed', 'inProgress', 'halted'),
                'Existing draft or unsupported release state; resolve it separately in Console')
        require(isinstance(release.get('versionCodes'), list) and release['versionCodes'] and
                all(isinstance(v, str) and re.fullmatch(r'[1-9][0-9]*', v) for v in release['versionCodes']),
                'Existing release has invalid version codes')
    return copy.deepcopy(track)


def append_draft(track, code):
    # PUT is a desired-state update: retain every existing release, including all metadata.
    payload = copy.deepcopy(track)
    payload.setdefault('releases', []).append({'name': 'Manual draft ' + str(code),
                                              'versionCodes': [str(code)], 'status': 'draft'})
    return payload


def verify_preservation(expected, actual):
    require(isinstance(actual, dict) and actual.get('track') == expected['track'], 'Updated track ID changed')
    require(isinstance(actual.get('releases'), list), 'Updated track releases missing')
    # Allow release ordering only. No dropped versions, changed states, rollout fractions,
    # notes, metadata, or unexpected additional drafts/defaults are accepted.
    canonical = lambda releases: sorted(json.dumps(r, sort_keys=True, separators=(',', ':')) for r in releases)
    require(canonical(actual['releases']) == canonical(expected['releases']),
            'Track did not preserve every existing release and the new draft exactly')


def validate_version(value, floor, tracks, bundles, apks):
    require(re.fullmatch(r'[1-9][0-9]*', value), 'Invalid version code')
    require(re.fullmatch(r'[0-9]+', floor), 'Missing or invalid historical version floor')
    known = [int(floor)]
    known += [int(a['versionCode']) for a in bundles + apks]
    known += [int(v) for t in tracks for r in t.get('releases', []) for v in r.get('versionCodes', [])]
    code = int(value)
    require(max(known) < code <= 2100000000, 'Version must exceed every known and historical code, within Play limit')
    return code


def verify_bundle(path, fingerprint):
    expected = fingerprint.replace(':', '').upper()
    require(re.fullmatch(r'[0-9A-F]{64}', expected), 'Configure upload certificate SHA256')
    with zipfile.ZipFile(path) as bundle:
        require('base/manifest/AndroidManifest.xml' in bundle.namelist(), 'Not an Android bundle')
    result = subprocess.run(['jarsigner', '-J-Duser.language=en', '-verify', '-verbose', '-certs', str(path)],
                            capture_output=True, text=True, check=True)
    require('jar verified.' in result.stdout and 'jar is unsigned' not in result.stdout and
            'unsigned entries' not in result.stdout, 'AAB signature missing or incomplete')
    cert = subprocess.check_output(['keytool', '-J-Duser.language=en', '-printcert', '-jarfile', str(path)], text=True)
    found = re.findall(r'SHA256:\s*([0-9A-F:]+)', cert)
    require(len(found) == 1 and found[0].replace(':', '') == expected, 'Upload signer certificate mismatch')


def publish(call=request, build=None, verify=verify_bundle):
    target = env('PLAY_CLOSED_TRACK')
    value, floor = env('VERSION_CODE'), env('PLAY_VERSION_CODE_FLOOR')
    fingerprint = env('PLAY_UPLOAD_CERT_SHA256')
    for name in ('FORGE_RELEASE_STORE_FILE', 'FORGE_RELEASE_STORE_PASSWORD',
                 'FORGE_RELEASE_KEY_ALIAS', 'FORGE_RELEASE_KEY_PASSWORD'):
        env(name)
    require(Path(env('FORGE_RELEASE_STORE_FILE')).is_file(), 'Signing keystore missing')
    token = env('PLAY_TOKEN')
    edit = call(API + '/edits', token, 'POST', {})['id']
    require(re.fullmatch(r'[A-Za-z0-9_-]+', edit), 'Invalid edit ID')
    url = API + '/edits/' + edit
    committed = False
    try:
        tracks = call(url + '/tracks', token).get('tracks', [])
        original_track = validate_track(tracks, target)
        bundles = call(url + '/bundles', token).get('bundles', [])
        apks = call(url + '/apks', token).get('apks', [])
        code = validate_version(value, floor, tracks, bundles, apks)
        if build:
            build(code)
        else:
            subprocess.run(['bash', './gradlew', ':app:testDebugUnitTest', ':app:lintRelease', ':app:bundleRelease',
                            '-PversionCode=' + str(code), '--no-daemon', '--console=plain',
                            '--no-configuration-cache', '--no-build-cache'], check=True)
        path = Path('app/build/outputs/bundle/release/app-release.aab')
        verify(path, fingerprint)
        gate()  # Recheck current main and CI after the build, before any bundle upload.
        uploaded = call('https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/' +
                        PACKAGE + '/edits/' + edit + '/bundles?uploadType=media', token, 'POST', path.read_bytes(),
                        'application/octet-stream')
        require(int(uploaded['versionCode']) == code, 'Uploaded AAB version differs from approved code')
        # Only add a draft to this track. Never replace, edit, or drop its existing releases.
        track_url = url + '/tracks/' + urllib.parse.quote(target, safe='')
        payload = append_draft(original_track, code)
        updated = call(track_url, token, 'PUT', payload)
        verify_preservation(payload, updated)
        call(url + ':validate', token, 'POST')
        verify_preservation(payload, call(track_url, token))
        gate()
        call(url + ':commit?changesNotSentForReview=true&changesInReviewBehavior=ERROR_IF_IN_REVIEW', token, 'POST')
        committed = True
        print('Committed closed-track draft version ' + str(code) + '; inspect in Play Console.')
    finally:
        if not committed:
            # An in-review error does not invalidate the edit. Delete only our edit; never cancel a review.
            try:
                call(url, token, 'DELETE')
            except Exception:
                print('Edit cleanup failed; allow this edit to expire. Do not retry without inspection.', file=sys.stderr)


if __name__ == '__main__':
    try:
        require(len(sys.argv) == 2 and sys.argv[1] in ('gate', 'publish'), 'Use gate or publish')
        gate()
        if sys.argv[1] == 'publish':
            publish()
    except Exception as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
