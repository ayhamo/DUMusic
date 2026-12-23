/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

/**
 * The message of an answer that says the source really has nothing for the song. Every other message means the
 * question itself failed, so the song has to be asked again.
 */
const val NO_CANVAS = "No canvas for this song"
