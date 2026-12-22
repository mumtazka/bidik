use super::*;

impl Scene {
    /// Upright, already aspect-masked snapshot. First item is the local choice.
    /// The rest are alternatives for a single remote review, never UI suggestions.
    pub fn compose(&self, pixels: &[u8], subjects: &[Rect], max_scale: f64) -> Vec<Rect> {
        if pixels.len() != self.w * self.h
            || !max_scale.is_finite()
            || max_scale < 1.
            || !subjects.iter().all(|&s| valid(s))
        {
            return vec![];
        }
        let total = self.sum(FULL);
        let mut histogram = [0usize; 256];
        for &p in pixels {
            histogram[p as usize] += 1
        }
        let dark = histogram[..52].iter().sum::<usize>() * 2 > pixels.len();
        let floor = 1. / max_scale.min(if dark { 1.8 } else { 3.5 });
        if floor > 0.98 {
            return vec![FULL];
        }
        let mut anchors = vec![];
        // Local contrast peaks with suppression, including off-axis subjects.
        for y in 0..10 {
            for x in 0..10 {
                let (u, v) = (x as f64 / 10., y as f64 / 10.);
                anchors.push((self.sum([u, v, u + 0.1, v + 0.1]), u + 0.05, v + 0.05));
            }
        }
        anchors.sort_by(|a, b| b.0.total_cmp(&a.0));
        let mut peaks: Vec<(f64, f64)> = vec![];
        for (_, x, y) in anchors {
            if peaks.iter().all(|&(a, b)| (a - x).hypot(b - y) > 0.22) {
                peaks.push((x, y))
            }
            if peaks.len() == 6 {
                break;
            }
        }
        for &[x, y, r, b] in subjects {
            peaks.push(((x + r) / 2., (y + b) / 2.))
        }
        let mut options = vec![];
        for size in [1., 0.91, 0.84, 0.76, 0.67, 0.57, 0.46, 0.36, floor] {
            if size < floor {
                continue;
            }
            let mut add = |x: f64, y: f64| {
                let l = x.clamp(0., 1. - size);
                let t = y.clamp(0., 1. - size);
                let rect = [l, t, l + size, t + size];
                if subjects.iter().any(|&s| overlap(rect, s) + 1e-10 < area(s)) {
                    return;
                }
                let Some(features) = self.features(rect, subjects) else {
                    return;
                };
                let p = Proposal {
                    rect,
                    features,
                    score: 0.,
                };
                let [keep, density, edge, balance, _, placement, quiet, center, _, _, inner, head, foot, side] =
                    self.context(&p, subjects);
                // Penalize clipping and noisy shadows rather than equating texture with quality.
                let mut clipped = 0;
                for j in 0..10 {
                    for i in 0..10 {
                        let u = ((l + size * (i as f64 + 0.5) / 10.) * self.w as f64) as usize;
                        let v = ((t + size * (j as f64 + 0.5) / 10.) * self.h as f64) as usize;
                        if !(9..248).contains(&pixels[v * self.w + u]) {
                            clipped += 1
                        }
                    }
                }
                let score = 0.105 * keep
                    + 0.34 * density.min(0.76)
                    + 0.36 * edge
                    + 0.07 * balance
                    + 0.045 * size
                    + 0.11 * placement
                    + 0.12 * center
                    + 0.09 * inner
                    + 0.07 * (head + foot + side)
                    - 0.09 * (quiet - 0.24).abs()
                    - 0.0012 * clipped as f64
                    - 0.18 * (0.53 - keep).max(0.);
                options.push((score, rect, size));
            };
            for i in 0..5 {
                for j in 0..5 {
                    add((1. - size) * i as f64 / 4., (1. - size) * j as f64 / 4.)
                }
            }
            for &(x, y) in &peaks {
                add(x - size / 2., y - size / 2.)
            }
        }
        // A subject on a uniform field is easy to bisect even when most
        // gradients remain. Preserve the silhouette and a narrow margin.
        let isolated = self.sum([0.035, 0.035, 0.965, 0.965]) > 0.985 * total;
        let base = options[0].0;
        options.sort_by(|a, b| b.0.total_cmp(&a.0));
        let mut result = vec![FULL];
        if total > pixels.len() as f64 * 1.8 {
            if let Some(&(_, best, _)) = options.iter().find(|&&(s, [l, t, r, b], z)| {
                s > base + 0.018
                    && z >= 0.46
                    && self.sum([l, t, r, b]) >= total * (0.70 + 0.14 * (1. - z))
                    && (z >= 0.8
                        || !subjects.is_empty()
                        || self.sum([l + z * 0.03, t + z * 0.03, r - z * 0.03, b - z * 0.03])
                            >= 0.86 * total)
                    && (!isolated
                        || self.sum([l + z * 0.03, t + z * 0.03, r - z * 0.03, b - z * 0.03])
                            >= 0.985 * total)
            }) {
                result.insert(0, best);
            }
        }
        // Reserve one slot per available scale band, then fill with diverse views.
        for (lo, hi) in [(0.78, 0.98), (0.54, 0.78), (0., 0.54), (0., 1.)] {
            for &(_, r, size) in &options {
                if !(lo..hi).contains(&size) {
                    continue;
                }
                if result.iter().all(|&s| {
                    let intersection = overlap(r, s);
                    intersection / (area(r) + area(s) - intersection) < 0.82
                }) {
                    result.push(r);
                    if result.len() == 8 {
                        return result;
                    }
                    if hi < 1. {
                        break;
                    }
                }
            }
        }
        result
    }
}

#[test]
fn feasibility_and_keep() {
    let blank = vec![40; 320 * 240];
    let s = Scene::new(&blank, 320, 240).unwrap();
    let views = s.compose(&blank, &[], 3.);
    assert_eq!(views[0], FULL);
    assert_eq!(views.len(), 8);
    assert_eq!(s.compose(&blank, &[], 1.), [FULL]);
    assert!(s.compose(&blank, &[], f64::NAN).is_empty());
    let roi = [0.12, 0.08, 0.48, 0.4];
    for i in 0..101 {
        let cap = 1. + i as f64 / 25.;
        for r in s.compose(&blank, &[roi], cap) {
            assert!(valid(r) && overlap(r, roi) + 1e-9 >= area(roi));
            assert!(cap * (r[2] - r[0]) >= 1. - 1e-9);
            assert!((r[2] - r[0] - r[3] + r[1]).abs() < 1e-9);
        }
    }
}
#[test]
fn content_moves_choice() {
    for offset in [20, 240] {
        let mut pixels = vec![100; 320 * 240];
        for y in 95..145 {
            for x in offset..offset + 50 {
                pixels[y * 320 + x] = ((x * 31 + y * 17) % 255) as u8
            }
        }
        let s = Scene::new(&pixels, 320, 240).unwrap();
        let first = s.compose(&pixels, &[], 3.)[0];
        assert_ne!(first, FULL);
        assert!(first[0] * 320. < offset as f64 && first[2] * 320. > (offset + 50) as f64);
    }
}
