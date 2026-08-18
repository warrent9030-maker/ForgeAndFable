package com.forgeandfable.domain.player

/**
 * Decides which Media3 session controllers may connect for Android Auto / Automotive.
 *
 * Trusted system controllers stay accepted. Android Auto and Automotive media hosts are
 * allowlisted even when a developer DHU session is not marked trusted. Media Controller Test
 * packages are accepted only in debug builds.
 */
internal object CarMediaControllerPolicy {
    const val ANDROID_AUTO_PACKAGE = "com.google.android.projection.gearhead"
    const val AUTOMOTIVE_MEDIA_PACKAGE = "com.android.car.media"
    const val MEDIA3_CONTROLLER_TEST_PACKAGE = "androidx.media3.testapp.controller"
    const val LEGACY_MEDIA_CONTROLLER_TEST_PACKAGE = "com.example.android.mediacontroller"

    private val carHosts = setOf(ANDROID_AUTO_PACKAGE, AUTOMOTIVE_MEDIA_PACKAGE)
    private val debugTestControllers = setOf(
        MEDIA3_CONTROLLER_TEST_PACKAGE,
        LEGACY_MEDIA_CONTROLLER_TEST_PACKAGE,
    )

    fun shouldAccept(
        controllerPackage: String,
        appPackage: String,
        isTrusted: Boolean,
        allowDebugTestControllers: Boolean,
    ): Boolean {
        if (controllerPackage == appPackage || isTrusted) return true
        if (controllerPackage in carHosts) return true
        if (!allowDebugTestControllers) return false
        // The app's own instrumentation runs under "<appPackage>.test" and would
        // otherwise be refused, leaving the car browse tree with no automated
        // coverage. Debug builds only.
        return controllerPackage in debugTestControllers ||
            controllerPackage == "$appPackage$INSTRUMENTATION_SUFFIX"
    }

    private const val INSTRUMENTATION_SUFFIX = ".test"
}
