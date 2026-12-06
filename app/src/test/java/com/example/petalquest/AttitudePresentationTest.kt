package com.example.petalquest

import com.petalquest.core.ui.hasFailedAttitude
import com.petalquest.core.ui.currentPrivilegeTitle
import org.junit.Assert.*
import org.junit.Test

class AttitudePresentationTest {
 @Test fun explicitFailureOverridesAnyScoreWithoutInferringMissingChecks() {
  assertTrue(hasFailedAttitude(1))
  assertTrue(hasFailedAttitude(3))
  assertFalse(hasFailedAttitude(0))
  assertFalse(hasFailedAttitude(-1))
 }
 @Test fun legacyMakeUpTitleBecomesSingleCanonicalSkinCare() {
  assertEquals("Skin Care",currentPrivilegeTitle("make_up_stylist","Make Up stylist"))
  assertEquals("Skin Care",currentPrivilegeTitle("skin-care","Skin care"))
  assertEquals("Google Photos",currentPrivilegeTitle("google_photos","Google Photos"))
 }
}
