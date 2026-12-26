/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The user's own music: where it is, what is kept of it here, and what can be done with a song.

use crate::api::Http;
use ureq::{Body, http::Response};

pub(in crate::api) fn cover(http: &Http, url: &str) -> Result<Response<Body>, ureq::Error> {
    let response = http.request("/fork/own/cover", Some(("url", url))).call()?;
    match response.status() {
        status if status.is_success() => Ok(response),
        status => Err(ureq::Error::StatusCode(status.as_u16())),
    }
}
