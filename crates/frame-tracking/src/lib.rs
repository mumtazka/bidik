// Similarity transform in upright luma pixels, preserving aspect and rotation.
type Point = (f32, f32);
#[derive(Clone, Copy, Debug)]
pub struct Motion {
    pub a: f32,
    pub b: f32,
    pub x: f32,
    pub y: f32,
}
impl Motion {
    pub const ID: Self = Self {
        a: 1.,
        b: 0.,
        x: 0.,
        y: 0.,
    };
    pub fn map(self, (x, y): Point) -> Point {
        (
            self.a * x - self.b * y + self.x,
            self.b * x + self.a * y + self.y,
        )
    }
    pub fn then(self, next: Self) -> Self {
        let (x, y) = next.map((self.x, self.y));
        Self {
            a: self.a * next.a - self.b * next.b,
            b: self.a * next.b + self.b * next.a,
            x,
            y,
        }
    }
    pub fn scale(self) -> f32 {
        self.a.hypot(self.b)
    }
}
fn sub(a: Point, b: Point) -> Point {
    (a.0 - b.0, a.1 - b.1)
}
fn norm(a: Point) -> f32 {
    a.0 * a.0 + a.1 * a.1
}
pub struct Frame {
    pub data: Vec<u8>,
    pub w: usize,
    pub h: usize,
}
impl Frame {
    fn corners(&self) -> Vec<Point> {
        // Keep one response per cell. Reuse it at all contrast thresholds.
        let mut cells = [((0., 0.), 0.); 120];
        let (mut strong, mut medium, mut weak) = (0, 0, 0);
        let w = self.w;
        for j in 0..10 {
            for i in 0..12 {
                let mut best = 6.;
                let mut p = None;
                for y in (6 + j * (self.h - 12) / 10..6 + (j + 1) * (self.h - 12) / 10).step_by(3) {
                    for x in (6 + i * (w - 12) / 12..6 + (i + 1) * (w - 12) / 12).step_by(3) {
                        let (mut a, mut b, mut c) = (0., 0., 0.);
                        for k in [
                            y * w + x,
                            y * w + x + 2,
                            (y + 2) * w + x,
                            (y + 2) * w + x + 2,
                        ] {
                            let dx = self.data[k + 1] as f32 - self.data[k - 1] as f32;
                            let dy = self.data[k + w] as f32 - self.data[k - w] as f32;
                            a += dx * dx;
                            b += dy * dy;
                            c += dx * dy;
                        }
                        let score = (a * b - c * c) / (a + b + 1.);
                        if score > best {
                            best = score;
                            p = Some((x as f32, y as f32))
                        }
                    }
                }
                if let Some(point) = p {
                    cells[j * 12 + i] = (point, best);
                    strong += usize::from(best > 900.);
                    medium += usize::from(best > 90.);
                    weak += usize::from(best > 25.);
                }
            }
        }
        let threshold = if strong >= 35 {
            900.
        } else if medium >= 20 {
            90.
        } else if weak >= 20 {
            25.
        } else {
            6.
        };
        cells
            .into_iter()
            .filter_map(|(p, v)| (v > threshold).then_some(p))
            .collect()
    }
    fn search(&self, next: &Self, p: Point, center: Point, r: i32) -> Option<Point> {
        let w = self.w;
        let k = p.1 as usize * w + p.0 as usize;
        let mut best = 25 * 38;
        let mut out = None;
        for y in (center.1 as i32 - r).max(2)..=(center.1 as i32 + r).min(self.h as i32 - 3) {
            for x in (center.0 as i32 - r).max(2)..=(center.0 as i32 + r).min(w as i32 - 3) {
                let n = y as usize * w + x as usize;
                let mut err = 0;
                for row in 0..5 {
                    let offset = row * w;
                    for col in 0..5 {
                        let u = offset + col;
                        err += self.data[k + u - 2 * w - 2].abs_diff(next.data[n + u - 2 * w - 2])
                            as i32;
                    }
                    if err >= best {
                        break;
                    }
                }
                if err < best {
                    best = err;
                    out = Some((x as f32, y as f32))
                }
            }
        }
        out
    }
    fn half(&self) -> Self {
        let (w, h) = (self.w / 2, self.h / 2);
        let mut data = Vec::with_capacity(w * h);
        for y in 0..h {
            for x in 0..w {
                let i = 2 * (y * self.w + x);
                let d = &self.data;
                data.push(
                    ((d[i] as u16
                        + d[i + 1] as u16
                        + d[i + self.w] as u16
                        + d[i + self.w + 1] as u16)
                        / 4) as u8,
                );
            }
        }
        Self { w, h, data }
    }
    fn flow(&self, next: &Self, coarse: (&Self, &Self), p: Point) -> Option<Point> {
        let u = ((p.0 / 2.).floor(), (p.1 / 2.).floor());
        if u.0 < 2. || u.1 < 2. || u.0 + 3. > coarse.0.w as f32 || u.1 + 3. > coarse.0.h as f32 {
            return None;
        }
        let v = coarse.0.search(coarse.1, u, u, 13)?;
        self.search(next, p, (p.0 + 2. * (v.0 - u.0), p.1 + 2. * (v.1 - u.1)), 2)
    }
    pub fn estimate(&self, next: &Self) -> Option<(Motion, usize, f32)> {
        self.estimate_zoom(next, 1.)
    }
    /// Observed lens ratio is only a search prior. Each match must survive
    /// reverse search and a robust fit in actual frame coordinates.
    pub fn estimate_zoom(&self, next: &Self, zoom: f32) -> Option<(Motion, usize, f32)> {
        if !(0.5..=2.).contains(&zoom) {
            return None;
        }
        if self.w < 40
            || self.h < 40
            || self.w != next.w
            || self.h != next.h
            || self.w.checked_mul(self.h)? != self.data.len()
            || self.data.len() != next.data.len()
        {
            return None;
        }
        let corners = self.corners();
        if corners.len() < 15 {
            return None;
        }
        if self.data == next.data {
            return Some((Motion::ID, corners.len(), 0.));
        }
        let mut pairs = Vec::with_capacity(corners.len());
        if (zoom - 1.).abs() > 0.02 {
            let project = |(x, y): Point, z: f32| {
                let (cx, cy) = ((self.w - 1) as f32 / 2., (self.h - 1) as f32 / 2.);
                ((x - cx) * z + cx, (y - cy) * z + cy)
            };
            for &p in &corners {
                if let Some(q) = self.search(next, p, project(p, zoom), 8) {
                    if next
                        .search(self, q, project(q, zoom.recip()), 8)
                        .is_some_and(|back| norm(sub(back, p)) <= 2.)
                    {
                        pairs.push((p, q));
                    }
                }
            }
            if let Some(m) = Self::fit(&pairs, corners.len(), zoom) {
                return Some(m);
            }
            pairs.clear();
        }
        for &p in &corners {
            if let Some(q) = self.search(next, p, p, 6) {
                if next
                    .search(self, q, q, 6)
                    .is_some_and(|b| norm(sub(b, p)) <= 2.)
                {
                    pairs.push((p, q))
                }
            }
        }
        if let Some(m) = Self::fit(&pairs, corners.len(), 1.) {
            return Some(m);
        }
        let (a, b) = (self.half(), next.half());
        pairs.clear();
        for &p in &corners {
            if let Some(q) = self.flow(next, (&a, &b), p) {
                if next
                    .flow(self, (&b, &a), q)
                    .is_some_and(|back| norm(sub(back, p)) <= 2.)
                {
                    pairs.push((p, q))
                }
            }
        }
        Self::fit(&pairs, corners.len(), 1.)
    }
    fn fit(pairs: &[(Point, Point)], total: usize, zoom: f32) -> Option<(Motion, usize, f32)> {
        let n = pairs.len();
        if n < 15 || n * 3 < total {
            return None;
        }
        let mut best = Vec::with_capacity(n);
        let mut ins = Vec::with_capacity(n);
        for i in 0..n {
            let (p, q) = pairs[i];
            let (u, v) = pairs[(i * 31 + 7) % n];
            let d = sub(u, p);
            let e = sub(v, q);
            let mag = norm(d);
            if mag < 400. {
                continue;
            }
            let mut m = Motion {
                a: (d.0 * e.0 + d.1 * e.1) / mag,
                b: (d.0 * e.1 - d.1 * e.0) / mag,
                x: 0.,
                y: 0.,
            };
            (m.x, m.y) = sub(q, m.map(p));
            ins.clear();
            ins.extend(
                pairs
                    .iter()
                    .copied()
                    .filter(|(a, b)| norm(sub(m.map(*a), *b)) < 4.),
            );
            if ins.len() > best.len() {
                std::mem::swap(&mut best, &mut ins)
            }
            if best.len() == n {
                break;
            }
        }
        let len = best.len();
        if len < 15 || len * 5 < n * 3 {
            return None;
        }
        let mean = |side: bool| {
            let mut s = (0., 0.);
            for &(a, b) in &best {
                let p = if side { a } else { b };
                s.0 += p.0;
                s.1 += p.1
            }
            (s.0 / len as f32, s.1 / len as f32)
        };
        let (p, q) = (mean(true), mean(false));
        let (mut a, mut b, mut mag) = (0., 0., 0.);
        for &(u, v) in &best {
            let d = sub(u, p);
            let e = sub(v, q);
            a += d.0 * e.0 + d.1 * e.1;
            b += d.0 * e.1 - d.1 * e.0;
            mag += norm(d)
        }
        if mag < 900. * len as f32 {
            return None;
        }
        let mut m = Motion {
            a: a / mag,
            b: b / mag,
            x: 0.,
            y: 0.,
        };
        (m.x, m.y) = sub(q, m.map(p));
        let rms = (best
            .iter()
            .map(|(a, b)| norm(sub(m.map(*a), *b)))
            .sum::<f32>()
            / len as f32)
            .sqrt();
        ((0.91..1.1).contains(&(m.scale() / zoom)) && rms < 1.3).then_some((m, len, rms))
    }
}
#[derive(Default)]
pub struct Dwell {
    since: Option<u64>,
    last: u64,
}
impl Dwell {
    pub fn guide(&mut self, t: u64, delta: Point, scale: f32, roll: f32, stable: bool) -> i32 {
        let (x, y) = delta;
        if t <= self.last || t - self.last > 200 || !stable {
            self.since = None
        }
        self.last = t;
        let d = if x.abs() > 0.02 && x.abs() >= y.abs() {
            if x < 0. {
                1
            } else {
                2
            }
        } else if y.abs() > 0.02 {
            if y < 0. {
                3
            } else {
                4
            }
        } else if roll.abs() > 2. {
            5
        } else if scale < 0.95 {
            6
        } else if scale > 1.05 {
            7
        } else {
            0
        };
        if d != 0 || !stable {
            self.since = None;
            return d;
        }
        if t - *self.since.get_or_insert(t) >= 400 {
            8
        } else {
            0
        }
    }
}
#[test]
fn timing() {
    let mut d = Dwell::default();
    for t in (0..400).step_by(50) {
        assert_eq!(d.guide(t, (0., 0.), 1., 0., true), 0)
    }
    assert_eq!(d.guide(400, (0., 0.), 1., 0., true), 8);
    assert_eq!(d.guide(401, (0., 0.), 1., 0., false), 0);
    assert_eq!(d.guide(999, (0., 0.), 1., 0., true), 0);
    for (i, p) in [(-0.1, 0.), (0.1, 0.), (0., -0.1), (0., 0.1)]
        .into_iter()
        .enumerate()
    {
        assert_eq!(d.guide(1000 + i as u64, p, 1., 0., true), 1 + i as i32)
    }
}
#[test]
fn motion() {
    let frame = |a: f32, b: f32, x: f32, y: f32, seed: u32| Frame {
        w: 320,
        h: 240,
        data: (0..76800)
            .map(|i| {
                let u = (i % 320) as f32 - x;
                let v = (i / 320) as f32 - y;
                let px = ((a * u + b * v) / (a * a + b * b)).round() as i32;
                let py = ((a * v - b * u) / (a * a + b * b)).round() as i32;
                let n = ((px + py * 320) as u32 ^ seed).wrapping_mul(2654435761);
                (n ^ (n >> 14)) as u8
            })
            .collect(),
    };
    let f = frame(1., 0., 0., 0., 0);
    for (a, b, x, y) in [
        (1., 0., 5., -3.),
        (1.03, 0., -5., -4.),
        (1., 0.024, 3., -4.),
    ] {
        let g = frame(a, b, x, y, 0);
        let (m, n, rms) = f.estimate(&g).unwrap();
        let gt = Motion { a, b, x, y };
        let err = [(0., 0.), (320., 0.), (0., 240.), (320., 240.)]
            .into_iter()
            .map(|p| norm(sub(m.map(p), gt.map(p))).sqrt())
            .fold(0., f32::max);
        println!("GT {gt:?} estimated {m:?} inliers={n} rms={rms} max_corner_px={err}");
        assert!(err < 0.6);
    }
    assert!(f.estimate(&frame(1., 0., 0., 0., 1234567)).is_none());
    assert!(f
        .estimate(&Frame {
            w: 320,
            h: 240,
            data: vec![0; 76800]
        })
        .is_none());
}
impl Frame {
    /// Validate the cumulative transform with photometric correlation inside the original target.
    pub fn agrees(&self, current: &Frame, m: Motion, rect: [f32; 4]) -> bool {
        if self.w != current.w
            || self.h != current.h
            || self.w.checked_mul(self.h) != Some(self.data.len())
            || self.data.len() != current.data.len()
        {
            return false;
        }
        if ![m.a, m.b, m.x, m.y].iter().all(|x| x.is_finite()) || m.scale() < 0.05 {
            return false;
        }
        let [l, t, r, b] = rect;
        if !(0.0 <= l && l < r && r <= 1.0 && 0.0 <= t && t < b && b <= 1.0) {
            return false;
        }
        let (mut n, mut sx, mut sy, mut xx, mut yy, mut xy) = (0f64, 0., 0., 0., 0., 0.);
        // Small boxes previously failed even at identity: stride 4 left
        // fewer than 120 samples. Require coverage in addition to texture.
        let width = (r * self.w as f32) as usize - (l * self.w as f32) as usize;
        let height = (b * self.h as f32) as usize - (t * self.h as f32) as usize;
        let stride = (width.min(height) / 12).clamp(1, 4);
        let expected = width.div_ceil(stride) * height.div_ceil(stride);
        for j in ((t * self.h as f32) as usize..(b * self.h as f32) as usize).step_by(stride) {
            for i in ((l * self.w as f32) as usize..(r * self.w as f32) as usize).step_by(stride) {
                let (a, b) = m.map((i as f32, j as f32));
                if a < 0. || b < 0. || a.round() >= self.w as f32 || b.round() >= self.h as f32 {
                    continue;
                }
                let x = self.data[j * self.w + i] as f64;
                let y = current.data[b.round() as usize * self.w + a.round() as usize] as f64;
                n += 1.;
                sx += x;
                sy += y;
                xx += x * x;
                yy += y * y;
                xy += x * y;
            }
        }
        let denom = ((n * xx - sx * sx) * (n * yy - sy * sy)).sqrt();
        n >= 48.
            && n >= expected as f64 * 0.55
            && denom > n * n * 6.
            && (n * xy - sx * sy) / denom > 0.68
    }
}
#[test]
fn reference_and_occlusion() {
    let mut f = Frame {
        w: 160,
        h: 120,
        data: (0..19200).map(|i| (i * 33) as u8).collect(),
    };
    let q = [0.25, 0.25, 0.75, 0.75];
    assert!(f.agrees(&f, Motion::ID, q));
    let other = Frame {
        w: f.w,
        h: f.h,
        data: f.data.clone(),
    };
    for j in 30..90 {
        f.data[j * 160 + 40..j * 160 + 120].fill(125)
    }
    assert!(!f.agrees(&other, Motion::ID, q))
}
#[test]
fn low_contrast_translation_recovery_and_cut() {
    let frame = |offset: usize, seed: u32| Frame {
        w: 320,
        h: 240,
        data: (0..76800)
            .map(|i| {
                let k = ((i + offset) as u32 ^ seed).wrapping_mul(2654435761);
                15 + ((k ^ (k >> 14)) % 6) as u8 + ((i / 320 / 30) % 2 * 5) as u8
            })
            .collect(),
    };
    let f = frame(0, 0);
    let blocked = Frame {
        w: f.w,
        h: f.h,
        data: vec![16; f.data.len()],
    };
    assert!(f.estimate(&blocked).is_none());
    let shifted = frame(9, 0);
    let (m, _, _) = f.estimate(&shifted).unwrap();
    assert!((m.x + 9.).abs() < 0.3 && m.y.abs() < 0.3);
    assert!(f.agrees(&shifted, m, [0.2, 0.2, 0.8, 0.8]));
    assert!(f.estimate(&frame(0, 123456)).is_none());
}

#[test]
fn small_zoom_target_and_cut() {
    let frame = Frame {
        w: 320,
        h: 240,
        data: (0..320 * 240usize)
            .map(|k| {
                let noise = |x: usize| {
                    let v = (x as u32).wrapping_mul(747796405).wrapping_add(2891336453);
                    let w = ((v >> ((v >> 28) + 4)) ^ v).wrapping_mul(277803737);
                    (w ^ (w >> 22)) & 255
                };
                ((noise(k) + noise(k + 1) + noise(k + 320) + noise(k + 321)) / 4) as u8
            })
            .collect(),
    };
    let target = [0.46, 0.46, 0.54, 0.54];
    assert!(frame.agrees(&frame, Motion::ID, target));
    assert!(!frame.agrees(
        &frame,
        Motion {
            x: 17.,
            ..Motion::ID
        },
        target
    ));
    let mut last = Frame {
        w: 320,
        h: 240,
        data: frame.data.clone(),
    };
    let mut total = Motion::ID;
    for i in 1..=4 {
        let factor = 1.14_f32.powi(i);
        let mut zoomed = Frame {
            w: 320,
            h: 240,
            data: vec![0; 320 * 240],
        };
        for (k, v) in zoomed.data.iter_mut().enumerate() {
            let x = (((k % 320) as f32 - 159.5) / factor + 159.5).round() as usize;
            let y = (((k / 320) as f32 - 119.5) / factor + 119.5).round() as usize;
            *v = frame.data[y * 320 + x]
        }
        let step = last
            .estimate_zoom(&zoomed, 1.14)
            .unwrap_or_else(|| panic!("stage {i}"))
            .0;
        total = total.then(step);
        assert!((total.scale() - factor).abs() < 0.02);
        assert!(frame.agrees(&zoomed, total, target));
        last = zoomed;
    }
    let mut covered = last;
    for y in 96..144 {
        covered.data[y * 320 + 125..y * 320 + 195].fill(110)
    }
    assert!(!frame.agrees(&covered, total, target));
}
