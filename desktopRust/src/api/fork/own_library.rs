/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! The user's own music: its library, its pages, its search and its place on Home.

use crate::{
    api::{Client, Request},
    models::fork::own_library::{
        Hits, HomePart, List, ListPart, Next, Order, OwnPage, Play, Radio, Shelf, Songs, Sources,
    },
};
use serde_json::json;

pub fn sources(client: &Client) -> Request<Sources> {
    client.get("/fork/own-library/sources", &[])
}

/// Without an `order` it comes in the source's own.
pub fn list(
    client: &Client,
    source: &str,
    list: List,
    order: Option<Order>,
    part: Next,
) -> Request<ListPart> {
    let name = order.map(|it| format!("{it:?}")).unwrap_or_default();
    let of = |sorted: List| if sorted == list { name.as_str() } else { "" };
    client.get(
        "/fork/own-library/list",
        &[
            ("source", source),
            ("list", &format!("{list:?}")),
            ("songOrder", of(List::Songs)),
            ("albumOrder", of(List::Albums)),
            ("offset", &part.offset.to_string()),
            ("limit", &part.limit.to_string()),
        ],
    )
}

pub fn page(client: &Client, id: &str) -> Request<OwnPage> {
    client.get("/fork/own-library/page", &[("id", id)])
}

/// Keeps an album or a playlist on this device. `own::unkeep` takes it off again.
pub fn keep(client: &Client, id: &str) -> Request<()> {
    client
        .patient()
        .post("/fork/own-library/keep", &json!({ "id": id }))
}

pub fn more(client: &Client, id: &str, part: Next) -> Request<Songs> {
    client.get(
        "/fork/own-library/more",
        &[
            ("id", id),
            ("offset", &part.offset.to_string()),
            ("limit", &part.limit.to_string()),
        ],
    )
}

/// Every song of a playlist.
pub fn songs(client: &Client, id: &str) -> Request<Songs> {
    client
        .patient()
        .get("/fork/own-library/songs", &[("id", id)])
}

pub fn shelves(client: &Client) -> Request<Vec<Shelf>> {
    client.get("/fork/own-library/shelves", &[])
}

pub fn search(client: &Client, text: &str) -> Request<Hits> {
    client.get("/fork/own-library/search", &[("q", text)])
}

pub fn home_order(client: &Client) -> Request<Vec<HomePart>> {
    client.get("/fork/own-library/home-order", &[])
}

pub fn set_home_order(client: &Client, order: &[&str]) -> Request<()> {
    client.post("/fork/own-library/home-order", &json!({ "order": order }))
}

pub fn play(client: &Client, what: Play) {
    client.play("/fork/own-library/play", what);
}

/// All songs of a page, also those it hasn't shown yet.
pub fn play_page(client: &Client, id: &str, shuffled: bool) -> Request<()> {
    client.patient().post(
        "/fork/own-library/play-page",
        &json!({ "id": id, "shuffled": shuffled }),
    )
}

pub fn radio(client: &Client, id: &str) -> Request<Radio> {
    client
        .patient()
        .post_for("/fork/own-library/radio", &json!({ "id": id }))
}

/// `seen` are the songs on the page, which are all there are when it `is_whole`.
pub fn remove(
    client: &Client,
    id: &str,
    seen: &[&str],
    is_whole: bool,
    index: usize,
) -> Request<()> {
    client.patient().post(
        "/fork/own-library/remove",
        &json!({ "id": id, "seen": seen, "isWhole": is_whole, "index": index }),
    )
}

pub fn reorder(client: &Client, id: &str, seen: &[&str], wanted: &[&str]) -> Request<()> {
    client.patient().post(
        "/fork/own-library/reorder",
        &json!({ "id": id, "seen": seen, "wanted": wanted }),
    )
}

pub fn delete(client: &Client, id: &str) -> Request<()> {
    client
        .patient()
        .post("/fork/own-library/delete", &json!({ "id": id }))
}
