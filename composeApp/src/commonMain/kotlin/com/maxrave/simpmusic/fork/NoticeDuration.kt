/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import multiplatform.network.cmptoast.ToastDuration

/** A message that is a whole sentence stays long enough to be read. */
fun noticeDuration(text: String): ToastDuration = if (text.length > 60) ToastDuration.Long else ToastDuration.Short
