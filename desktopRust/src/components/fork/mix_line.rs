/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! A curve of the Automix overview as it is drawn by hand: where its points snap to, and what a press and a drag make of it.

use crate::models::fork::mix::{Picture, Point};

/// More points than this a curve can't have.
pub const MOST_POINTS: usize = 128;
/// Closer than this, two points are at one place: a step.
const SAME: f64 = 1e-3;
/// How far from the pen a line may be, as a share of its height.
const PEN: f64 = 0.025;

fn same(one: f64, other: f64) -> bool {
    (one - other).abs() < SAME
}

/// What a point snaps to: quarters of the mix's beats, or 10 ms where it has none, and the very top and bottom.
pub fn snapped(picture: &Picture, at: Point, free: bool) -> Point {
    let sec = at.sec.clamp(0., picture.seconds.max(0.));
    if free {
        return Point { sec, ..at };
    }
    let height = match at.height {
        low if low < 0.04 => 0.,
        high if high > 0.96 => 1.,
        between => between,
    };
    let beats = &picture.beats;
    let sec = if picture.unit == "sec" || beats.len() < 2 {
        (sec * 100.).round() / 100.
    } else {
        // Past the last beat the mix goes on as before it.
        let next = beats.partition_point(|beat| *beat <= sec);
        let first = next.clamp(1, beats.len() - 1) - 1;
        let long = beats[first + 1] - beats[first];
        if long > 0. {
            beats[first] + ((sec - beats[first]) / long * 4.).round() / 4. * long
        } else {
            sec
        }
    };
    Point {
        sec: sec.clamp(0., picture.seconds.max(0.)),
        height,
    }
}

/// `points` with a new one, and which it is. None when it would be the third at one place.
pub fn with(points: &[Point], new: Point) -> Option<(Vec<Point>, usize)> {
    if points.iter().filter(|it| same(it.sec, new.sec)).count() > 1 {
        return None;
    }
    let index = points
        .iter()
        .position(|it| it.sec > new.sec && !same(it.sec, new.sec))
        .unwrap_or(points.len());
    let mut points = points.to_vec();
    points.insert(index, new);
    Some((points, index))
}

/// Whether a point is where the line starts or ends, at the edge of the mix.
pub fn at_edge(point: Point, seconds: f64) -> bool {
    point.sec < SAME || point.sec >= seconds - 0.01
}

/// `points` with one of them moved, and which it is now. Those it passes give way; as this starts from how they were,
/// they are back when it comes back.
pub fn moved(points: &[Point], index: usize, mut to: Point) -> (Vec<Point>, usize) {
    let was = points[index].sec;
    let twin = |at: Option<usize>| {
        at.and_then(|at| points.get(at))
            .is_some_and(|it| same(it.sec, was))
    };
    // The other end of a step holds it on its side.
    if (to.sec < was && twin(index.checked_sub(1))) || (to.sec > was && twin(Some(index + 1))) {
        to.sec = was;
    }
    let here = |it: &Point| same(it.sec, to.sec);
    let mut left: Vec<_> = points[..index]
        .iter()
        .copied()
        .filter(|it| it.sec < to.sec || here(it))
        .collect();
    let mut right: Vec<_> = points[index + 1..]
        .iter()
        .copied()
        .filter(|it| it.sec > to.sec || here(it))
        .collect();
    // Never a third at one place.
    while left.len() > 1 && here(&left[left.len() - 2]) {
        left.pop();
    }
    while right.len() > 1 && here(&right[1]) {
        right.remove(0);
    }
    if left.last().is_some_and(here) && right.first().is_some_and(here) {
        if to.sec < was {
            left.pop();
        } else {
            right.remove(0);
        }
    }
    let index = left.len();
    left.push(to);
    left.extend(right);
    (left, index)
}

/// How high the line is at a second; None where there is none.
pub fn height_at(points: &[Point], sec: f64) -> Option<f64> {
    let next = points.partition_point(|it| it.sec < sec);
    let (Some(before), Some(after)) = (next.checked_sub(1).map(|at| points[at]), points.get(next))
    else {
        return points.get(next).or(points.last()).map(|it| it.height);
    };
    let share = (sec - before.sec) / (after.sec - before.sec).max(1e-9);
    Some(before.height + (after.height - before.height) * share)
}

/// What the pointer drew without letting go. Over what it drew before, the newest pass counts.
#[derive(Clone, Debug, Default)]
pub struct Pen {
    path: Vec<Point>,
    last: Option<f64>,
}

impl Pen {
    pub fn to(&mut self, at: Point) {
        let last = self.last.unwrap_or(at.sec);
        let (low, high) = (last.min(at.sec), last.max(at.sec));
        self.path.retain(|it| {
            it.sec < low || it.sec > high || (same(it.sec, last) && !same(it.sec, at.sec))
        });
        let index = self.path.partition_point(|it| it.sec <= at.sec);
        self.path.insert(index, at);
        self.last = Some(at.sec);
    }

    /// `points` with what was drawn in the place of those under it.
    pub fn over(&self, points: &[Point]) -> Vec<Point> {
        let (Some(first), Some(last)) = (self.path.first(), self.path.last()) else {
            return points.to_vec();
        };
        let before = points
            .iter()
            .copied()
            .filter(|it| it.sec < first.sec && !same(it.sec, first.sec));
        let after = points
            .iter()
            .copied()
            .filter(|it| it.sec > last.sec && !same(it.sec, last.sec));
        before.chain(fewer(&self.path)).chain(after).collect()
    }
}

/// As few of the points as draw the same line, by Ramer, Douglas and Peucker.
fn fewer(path: &[Point]) -> Vec<Point> {
    let (Some(first), Some(last)) = (path.first(), path.last()) else {
        return Vec::new();
    };
    let long = (last.sec - first.sec).max(1e-6);
    let mut keep = vec![false; path.len()];
    keep[0] = true;
    keep[path.len() - 1] = true;
    let mut open = vec![(0, path.len() - 1)];
    while let Some((from, to)) = open.pop() {
        let (a, b) = (path[from], path[to]);
        let off = |at: usize| {
            let share = (path[at].sec - a.sec) / (b.sec - a.sec).max(1e-6 * long);
            (path[at].height - (a.height + (b.height - a.height) * share)).abs()
        };
        let farthest = (from + 1..to).max_by(|one, other| off(*one).total_cmp(&off(*other)));
        if let Some(at) = farthest.filter(|at| off(*at) > PEN) {
            keep[at] = true;
            open.extend([(from, at), (at, to)]);
        }
    }
    path.iter()
        .zip(keep)
        .filter_map(|(point, keep)| keep.then_some(*point))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::{Pen, at_edge, height_at, moved, snapped, with};
    use crate::models::fork::mix::Point;

    pub fn points(all: &[(f64, f64)]) -> Vec<Point> {
        all.iter()
            .map(|&(sec, height)| Point { sec, height })
            .collect()
    }

    fn at(sec: f64, height: f64) -> Point {
        Point { sec, height }
    }

    #[test]
    fn a_point_snaps_to_quarters_of_a_beat_and_to_the_top_and_bottom() {
        let mut picture = super::super::mix::tests::picture();
        picture.beats = (0..=32).map(|beat| f64::from(beat) * 0.5).collect();
        assert_eq!(snapped(&picture, at(1.05, 0.97), false), at(1., 1.));
        assert_eq!(snapped(&picture, at(1.07, 0.03), false), at(1.125, 0.));
        assert_eq!(snapped(&picture, at(1.07, 0.03), true), at(1.07, 0.03));
        assert_eq!(
            snapped(&picture, at(99., 0.5), true),
            at(16., 0.5),
            "never past the mix's end"
        );
        assert_eq!(snapped(&picture, at(99., 0.5), false), at(16., 0.5));
        assert_eq!(snapped(&picture, at(-3., 0.5), false), at(0., 0.5));
        picture.unit = "sec".into();
        assert_eq!(snapped(&picture, at(1.057, 0.5), false), at(1.06, 0.5));
    }

    #[test]
    fn a_third_point_never_shares_a_place() {
        let step = points(&[(0., 1.), (4., 1.), (4., 0.)]);
        assert!(with(&step, at(4., 0.5)).is_none());
        assert_eq!(with(&step, at(2., 0.5)).unwrap().1, 1);
        let (dragged, index) = moved(
            &points(&[(0., 1.), (4., 1.), (4., 0.), (8., 0.)]),
            3,
            at(4., 0.3),
        );
        assert_eq!(dragged.iter().filter(|it| it.sec == 4.).count(), 2);
        assert_eq!(dragged[index], at(4., 0.3));
    }

    #[test]
    fn a_point_passes_others_which_come_back() {
        let line = points(&[(0., 1.), (4., 0.5), (8., 0.2), (16., 0.)]);
        let (past, index) = moved(&line, 1, at(10., 0.4));
        assert_eq!(
            (past, index),
            (points(&[(0., 1.), (10., 0.4), (16., 0.)]), 1)
        );
        assert_eq!(moved(&line, 1, at(4., 0.5)).0, line);
        let step = points(&[(0., 1.), (4., 1.), (4., 0.)]);
        assert_eq!(
            moved(&step, 2, at(2., 0.)).0,
            step,
            "the other end of a step holds it"
        );
        assert!(at_edge(line[0], 16.) && at_edge(line[3], 16.) && !at_edge(line[1], 16.));
    }

    #[test]
    fn the_pen_takes_the_place_of_what_is_under_it() {
        let line = points(&[(0., 1.), (5., 1.), (16., 0.)]);
        let mut pen = Pen::default();
        for step in 0..=40 {
            pen.to(at(4. + f64::from(step) * 0.1, 0.5));
        }
        assert_eq!(
            pen.over(&line),
            points(&[(0., 1.), (4., 0.5), (8., 0.5), (16., 0.)])
        );
        pen.to(at(6., 0.9));
        let over = pen.over(&line);
        assert!(
            over.iter().all(|it| it.sec <= 6.1 || it.sec >= 8.),
            "{over:?}"
        );
        assert!(over.contains(&at(6., 0.9)));
    }

    #[test]
    fn a_line_goes_straight_from_point_to_point() {
        let line = points(&[(2., 0.), (4., 1.)]);
        assert_eq!(height_at(&line, 3.), Some(0.5));
        assert_eq!(height_at(&line, 0.), Some(0.));
        assert_eq!(height_at(&line, 9.), Some(1.));
        assert_eq!(height_at(&[], 1.), None);
    }
}
