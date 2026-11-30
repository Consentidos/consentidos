package com.veterinaria.consentidos.features.auth.domain.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginAttemptKeyTest {

    @Test
    void anAddressKeyShouldBePrefixedAndNeverContainTheAddressInClear() {
        LoginAttemptKey key = LoginAttemptKey.forAddress("203.0.113.7");

        assertTrue(key.value().startsWith("address:"));
        assertFalse(key.value().contains("203.0.113.7"));
        assertEquals("address:".length() + 64, key.value().length());
    }

    @Test
    void theSameAddressShouldAlwaysGiveTheSameKey() {
        assertEquals(LoginAttemptKey.forAddress("203.0.113.7"), LoginAttemptKey.forAddress("203.0.113.7"));
        assertNotEquals(LoginAttemptKey.forAddress("203.0.113.7"), LoginAttemptKey.forAddress("203.0.113.8"));
    }

    @Test
    void anAccountKeyShouldBePrefixedWithTheGoogleSubject() {
        assertEquals("account:sub-1", LoginAttemptKey.forAccount("sub-1").value());
    }

    @Test
    void aKeyShouldNotBeBuiltFromAnArbitraryString() {
        assertThrows(IllegalArgumentException.class, () -> new LoginAttemptKey("device-1"));
        assertThrows(IllegalArgumentException.class, () -> new LoginAttemptKey(null));
    }

    @Test
    void anAddressAndAnAccountShouldNeverShareAKey() {
        String address = "203.0.113.7";

        assertNotEquals(LoginAttemptKey.forAddress(address), LoginAttemptKey.forAccount(address));
    }
}
