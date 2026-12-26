/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! What the queue's tools and the pages' orders read (bridge/fork/Queue.kt).

use crate::models::track::Track;
use serde::{Deserialize, Serialize};
use std::rc::Rc;

/// What stands above the queue. `saved` is newest first.
#[derive(Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QueueTools {
    pub can_undo: bool,
    pub saved: Vec<SavedQueue>,
}

/// A queue put aside, which stands on song `index` of its `size`.
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SavedQueue {
    pub id: i64,
    pub name: String,
    pub index: i32,
    pub size: i32,
    pub position_ms: i64,
}

/// The order of an album's or a playlist's songs (PageSort.kt).
#[derive(Clone, Copy, Debug, Default, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PageSort {
    #[default]
    Original,
    Reversed,
    Title,
    TitleReversed,
}
impl PageSort {
    pub const ALL: [Self; 4] = [
        Self::Original,
        Self::Reversed,
        Self::Title,
        Self::TitleReversed,
    ];
}

/// `order`: the places the songs came from, in the order they stand now.
#[derive(Clone, Default, Deserialize)]
pub struct SortedPage {
    pub sort: PageSort,
    pub order: Vec<usize>,
}
impl SortedPage {
    pub fn arrange(&self, tracks: &Rc<Vec<Track>>) -> Rc<Vec<Track>> {
        if self.sort == PageSort::Original {
            return tracks.clone();
        }
        let places = self.order.iter();
        Rc::new(places.filter_map(|&at| tracks.get(at).cloned()).collect())
    }
}

/// The year Wrapped is about: in January still the one before, if that holds enough.
#[derive(Clone, Copy, Deserialize)]
pub struct WrappedYear {
    pub year: i16,
}

#[cfg(test)]
mod tests {
    use super::{PageSort, SortedPage};
    use crate::models::track::Track;
    use std::rc::Rc;

    #[test]
    fn songs_stand_in_the_order_the_server_gives() {
        let song = |title: &str| -> Track {
            serde_json::from_value(serde_json::json!({
                "videoId": title, "title": title, "isAvailable": true, "isExplicit": false,
            }))
            .unwrap()
        };
        let own = Rc::new(vec![song("b"), song("c"), song("a")]);
        let page = |json: &str| serde_json::from_str::<SortedPage>(json).unwrap();
        let sorted = page(r#"{"sort":"TITLE_REVERSED","order":[1,0,2]}"#);
        assert_eq!(sorted.sort, PageSort::TitleReversed);
        let titles = |tracks: &[Track]| tracks.iter().map(|t| t.title.clone()).collect::<Vec<_>>();
        assert_eq!(titles(&sorted.arrange(&own)), ["c", "b", "a"]);
        let same = page(r#"{"sort":"ORIGINAL","order":[0,1,2]}"#);
        assert!(Rc::ptr_eq(&same.arrange(&own), &own));
    }
}
