package com.forgeandfable.domain.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarMediaControllerPolicyTest {
    private val appPackage = "com.forgeandfable.debug"

    @Test
    fun acceptsOwnAppEvenWhenUntrusted() {
        assertTrue(
            CarMediaControllerPolicy.shouldAccept(
                controllerPackage = appPackage,
                appPackage = appPackage,
                isTrusted = false,
                allowDebugTestControllers = false,
            ),
        )
    }

    @Test
    fun acceptsTrustedExternalController() {
        assertTrue(
            CarMediaControllerPolicy.shouldAccept(
                controllerPackage = "com.android.systemui",
                appPackage = appPackage,
                isTrusted = true,
                allowDebugTestControllers = false,
            ),
        )
    }

    @Test
    fun acceptsAndroidAutoAndAutomotiveHostsWhenUntrusted() {
        assertTrue(
            CarMediaControllerPolicy.shouldAccept(
                controllerPackage = CarMediaControllerPolicy.ANDROID_AUTO_PACKAGE,
                appPackage = appPackage,
                isTrusted = false,
                allowDebugTestControllers = false,
            ),
        )
        assertTrue(
            CarMediaControllerPolicy.shouldAccept(
                controllerPackage = CarMediaControllerPolicy.AUTOMOTIVE_MEDIA_PACKAGE,
                appPackage = appPackage,
                isTrusted = false,
                allowDebugTestControllers = false,
            ),
        )
    }

    @Test
    fun acceptsMediaControllerTestAppsOnlyWhenDebugControllersAreEnabled() {
        listOf(
            CarMediaControllerPolicy.MEDIA3_CONTROLLER_TEST_PACKAGE,
            CarMediaControllerPolicy.LEGACY_MEDIA_CONTROLLER_TEST_PACKAGE,
        ).forEach { testPackage ->
            assertTrue(
                CarMediaControllerPolicy.shouldAccept(
                    controllerPackage = testPackage,
                    appPackage = appPackage,
                    isTrusted = false,
                    allowDebugTestControllers = true,
                ),
            )
            assertFalse(
                CarMediaControllerPolicy.shouldAccept(
                    controllerPackage = testPackage,
                    appPackage = appPackage,
                    isTrusted = false,
                    allowDebugTestControllers = false,
                ),
            )
        }
    }

    @Test
    fun rejectsUnknownUntrustedControllerEvenInDebug() {
        assertFalse(
            CarMediaControllerPolicy.shouldAccept(
                controllerPackage = "com.malware.controller",
                appPackage = appPackage,
                isTrusted = false,
                allowDebugTestControllers = true,
            ),
        )
    }
}
