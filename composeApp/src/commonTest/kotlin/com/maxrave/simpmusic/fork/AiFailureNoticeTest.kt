/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.domain.fork.AiTranslationFailure
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiFailureNoticeTest {
    private val notice = AiFailureNotice()

    @Test
    fun theSameReasonIsShownOnce() {
        assertTrue(notice.isNew(AiTranslationFailure.REJECTED, 1))
        assertFalse(notice.isNew(AiTranslationFailure.REJECTED, 1))
        assertTrue(notice.isNew(AiTranslationFailure.LIMIT, 1))
        assertFalse(notice.isNew(AiTranslationFailure.REJECTED, 1))
    }

    @Test
    fun newSettingsOrASuccessShowItAgain() {
        assertTrue(notice.isNew(AiTranslationFailure.REJECTED, 1))
        assertTrue(notice.isNew(AiTranslationFailure.REJECTED, 2))
        notice.worked()
        assertTrue(notice.isNew(AiTranslationFailure.REJECTED, 2))
    }

    @Test
    fun lyricsAlreadyInTheLanguageAreNoFailure() {
        assertFalse(notice.isNew(AiTranslationFailure.NOTHING_TO_TRANSLATE, 1))
    }
}
