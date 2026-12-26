package com.example.petalquest

import org.junit.Assert.*
import org.junit.Test

class PeakFeedbackTest {
    @Test fun firstLoadIsQuiet() = assertFalse(isNewPeak(-1, 5, 5))
    @Test fun newBestCanCelebrate() = assertTrue(isNewPeak(4, 5, 5))
    @Test fun retryAndReconquestAreQuiet() = assertFalse(isNewPeak(5, 5, 5))
    @Test fun correctionOrLossIsQuiet() = assertFalse(isNewPeak(4, 6, 3))
}
