package com.forgeandfable.domain.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KindleEmailValidatorTest {

    @Test
    fun acceptsValidKindleComAddresses() {
        assertTrue(KindleEmailValidator.isValid("user@kindle.com"))
        assertTrue(KindleEmailValidator.isValid("user.name@kindle.com"))
        assertTrue(KindleEmailValidator.isValid("user+tag@kindle.com"))
        assertTrue(KindleEmailValidator.isValid("user_name123@kindle.com"))
    }

    @Test
    fun acceptsValidFreeKindleComAddresses() {
        assertTrue(KindleEmailValidator.isValid("user@free.kindle.com"))
        assertTrue(KindleEmailValidator.isValid("john.doe@free.kindle.com"))
    }

    @Test
    fun rejectsBlankEmail() {
        assertFalse(KindleEmailValidator.isValid(""))
        assertFalse(KindleEmailValidator.isValid("   "))
    }

    @Test
    fun rejectsNonKindleDomains() {
        assertFalse(KindleEmailValidator.isValid("user@gmail.com"))
        assertFalse(KindleEmailValidator.isValid("user@kindle.co.uk"))
        assertFalse(KindleEmailValidator.isValid("user@mykindle.com"))
        assertFalse(KindleEmailValidator.isValid("user@kindle.org"))
    }

    @Test
    fun rejectsInvalidKindleSubdomain() {
        assertFalse(KindleEmailValidator.isValid("user@foo.kindle.com"))
        assertFalse(KindleEmailValidator.isValid("user@free.kindle.co.uk"))
    }

    @Test
    fun rejectsMissingAtSymbol() {
        assertFalse(KindleEmailValidator.isValid("userkindle.com"))
    }

    @Test
    fun validationMessageReturnsNullForBlank() {
        assertNull(KindleEmailValidator.validationMessage(""))
    }

    @Test
    fun validationMessageReturnsNullForValid() {
        assertNull(KindleEmailValidator.validationMessage("user@kindle.com"))
    }

    @Test
    fun validationMessageForMissingAt() {
        assertEquals(
            "Email must contain @",
            KindleEmailValidator.validationMessage("userkindle.com"),
        )
    }

    @Test
    fun validationMessageForWrongDomain() {
        assertEquals(
            "Must end with @kindle.com or @free.kindle.com",
            KindleEmailValidator.validationMessage("user@gmail.com"),
        )
    }

    @Test
    fun trimsWhitespaceBeforeValidation() {
        assertTrue(KindleEmailValidator.isValid("  user@kindle.com  "))
        assertNull(KindleEmailValidator.validationMessage("  user@kindle.com  "))
    }
}
