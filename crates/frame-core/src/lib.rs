mod compose;
mod context;
pub mod faces;
pub mod geometry;
pub mod vision;
use frame_infer::{score, Features};
pub type Rect = [f64; 4];
pub fn valid([x, y, r, b]: Rect) -> bool {
    x >= 0. && y >= 0. && r <= 1. && b <= 1. && x < r && y < b
}
fn area([x, y, r, b]: Rect) -> f64 {
    (r - x).max(0.) * (b - y).max(0.)
}
fn overlap(a: Rect, b: Rect) -> f64 {
    area([
        a[0].max(b[0]),
        a[1].max(b[1]),
        a[2].min(b[2]),
        a[3].min(b[3]),
    ])
}
pub fn safe(a: Rect, subjects: &[Rect]) -> bool {
    valid(a)
        && subjects
            .iter()
            .all(|&s| valid(s) && overlap(a, s) >= 0.95 * area(s))
}
pub struct Scene {
    w: usize,
    h: usize,
    table: Vec<f64>,
}
#[derive(Clone, Debug)]
pub struct Proposal {
    pub rect: Rect,
    pub score: f64,
    pub features: Features,
}
pub const FULL: Rect = [0., 0., 1., 1.];
impl Scene {
    pub fn new(data: &[u8], w: usize, h: usize) -> Option<Self> {
        if w < 4 || h < 4 || w.checked_mul(h)? != data.len() || data.len() > 32000000 {
            return None;
        }
        let mut table = vec![0.; (w + 1) * (h + 1)];
        for y in 0..h {
            let mut row = 0.;
            for x in 0..w {
                let i = y * w + x;
                let a = data[i] as f64;
                let l = data[i - usize::from(x > 0)] as f64;
                let u = data[i - if y > 0 { w } else { 0 }] as f64;
                let contrast = (2. * a - l - u).abs();
                row += ((a - l).abs() + (a - u).abs() + contrast * 0.4).min(180.);
                let j = y * (w + 1) + x + 1;
                table[j + w + 1] = row + table[j];
            }
        }
        Some(Self { w, h, table })
    }
    fn sum(&self, [x, y, r, b]: Rect) -> f64 {
        let idx = |a: f64, c: f64| {
            self.table[(c * self.h as f64).round() as usize * (self.w + 1)
                + (a * self.w as f64).round() as usize]
        };
        idx(r, b) + idx(x, y) - idx(x, b) - idx(r, y)
    }
    pub fn features(&self, a: Rect, subjects: &[Rect]) -> Option<Features> {
        if !safe(a, subjects) {
            return None;
        }
        let [x, y, r, b] = a;
        let (w, h) = (r - x, b - y);
        let s = self.sum(a).max(0.);
        let kept = s / self.table.last()?.max(1.);
        let fill = (kept / area(a)).min(3.) / 3.;
        let border =
            1. - self.sum([x + w * 0.04, y + h * 0.04, r - w * 0.04, b - h * 0.04]) / s.max(1.);
        let balance = 1.
            - ((self.sum([x, y, x + w / 2., b]) / s.max(1.) - 0.5).abs()
                + (self.sum([x, y, r, y + h / 2.]) / s.max(1.) - 0.5).abs());
        let mut place = 0.;
        for &[l, t, rr, bb] in subjects {
            let third = |q: f64| (q - 1. / 3.).abs().min((q - 2. / 3.).abs());
            let margin = ((l - x).min(r - rr) / w).min((t - y).min(b - bb) / h);
            place += (1. - third(((l + rr) / 2. - x) / w) - third(((t + bb) / 2. - y) / h))
                * (margin * 14.).clamp(0., 1.)
                + ((rr - l) * (bb - t) / area(a)).sqrt();
        }
        Some([
            kept,
            fill,
            1. - border,
            balance,
            area(a).sqrt(),
            place / subjects.len().max(1) as f64,
        ])
    }
    pub fn propose(
        &self,
        ratio: f64,
        subjects: &[Rect],
        model: Option<Features>,
    ) -> (&'static str, Vec<Proposal>) {
        self.select(self.generate(ratio, subjects, model, false))
    }
    fn generate(
        &self,
        ratio: f64,
        subjects: &[Rect],
        model: Option<Features>,
        modern: bool,
    ) -> Vec<Proposal> {
        let k = ratio * self.h as f64 / self.w as f64;
        if !(0.001..=1000.).contains(&k) {
            return vec![];
        }
        let mut all = vec![];
        for scale in [1., 0.88, 0.76, 0.64, 0.52, 0.94, 0.82, 0.70]
            .into_iter()
            .take(if modern { 8 } else { 5 })
        {
            let (w, h) = (scale * k.min(1.), scale * (1. / k).min(1.));
            let mut add = |x: f64, y: f64| {
                let (x, y) = (x.clamp(0., 1. - w), y.clamp(0., 1. - h));
                let rect = [x, y, x + w, y + h];
                if modern
                    && (all.len() >= 128
                        || subjects.iter().any(|&s| overlap(rect, s) + 1e-10 < area(s))
                        || all.iter().any(|p: &Proposal| p.rect == rect))
                {
                    return;
                }
                if let Some(features) = self.features(rect, subjects) {
                    all.push(Proposal {
                        rect,
                        features,
                        score: score(features, model),
                    })
                }
            };
            for u in 0..5 {
                for v in 0..3 {
                    add((1. - w) * u as f64 / 4., (1. - h) * v as f64 / 2.)
                }
            }
            for &[l, t, r, b] in subjects.iter().take(3) {
                for f in [0.5, 1. / 3., 2. / 3.] {
                    add((l + r) / 2. - f * w, (t + b) / 2. - f * h)
                }
            }
        }
        all
    }
    fn select(&self, mut all: Vec<Proposal>) -> (&'static str, Vec<Proposal>) {
        if all.is_empty() {
            return ("no_fit", vec![]);
        }
        if self.sum(FULL) < (self.w * self.h) as f64 * 1.8 {
            return ("low_information", vec![]);
        }
        all.sort_by(|a, b| {
            b.score
                .total_cmp(&a.score)
                .then(area(b.rect).total_cmp(&area(a.rect)))
        });
        if let Some(p) = all
            .iter()
            .find(|p| p.rect == FULL && all[0].score - p.score < 0.012)
        {
            return ("keep", vec![p.clone()]);
        }
        let mut out = Vec::<Proposal>::new();
        for p in all {
            if out.iter().all(|q| {
                let i = overlap(p.rect, q.rect);
                i < 0.80 * (area(p.rect) + area(q.rect) - i)
            }) {
                out.push(p)
            }
            if out.len() == 3 {
                break;
            }
        }
        ("ok", out)
    }
}
#[test]
fn geometry_and_groups() {
    let data: Vec<_> = (0..321 * 239).map(|x| (x * 37) as u8).collect();
    let scene = Scene::new(&data, 321, 239).unwrap();
    for i in 1..1001 {
        let ratio = i as f64 / 200.;
        let (_, ps) = scene.propose(ratio, &[], None);
        assert!(!ps.is_empty());
        for p in ps {
            let [x, y, r, b] = p.rect;
            assert!(
                valid(p.rect)
                    && p.score.is_finite()
                    && ((r - x) * 321. / ((b - y) * 239.) - ratio).abs() < 1e-9
            )
        }
    }
    let g = [[0., 0., 0.2, 0.2], [0.8, 0.8, 1., 1.]];
    assert!(scene.propose(1., &g, None).1.is_empty());
    assert_eq!(scene.propose(321. / 239., &g, None).0, "keep");
    assert!(!valid([f64::NAN, 0., 1., 1.]));
}
#[test]
fn integral() {
    let s = Scene::new(&(0..100).collect::<Vec<u8>>(), 10, 10).unwrap();
    for a in 1..9 {
        for b in a + 1..=10 {
            assert!(
                (s.sum([a as f64 / 10., 0.1, b as f64 / 10., 1.]) - (b - a) as f64 * 9. * 15.4)
                    .abs()
                    < 1e-8
            )
        }
    }
}
#[test]
fn localized_detail() {
    let mut data = vec![60; 320 * 240];
    for y in 62..177 {
        for x in 162..265 {
            data[320 * y + x] = if (x + y) % 2 == 0 { 220 } else { 0 }
        }
    }
    let s = Scene::new(&data, 320, 240).unwrap();
    let (_, p) = s.propose(4. / 3., &[], None);
    assert!(p.len() > 1 && p[0].rect != FULL);
    let g = [[0.01, 0.2, 0.25, 0.5]];
    let (_, p) = s.propose(4. / 3., &g, None);
    assert!(!p.is_empty() && p.iter().all(|v| safe(v.rect, &g)));
    for (i, v) in p.iter().enumerate() {
        for u in &p[..i] {
            let a = overlap(u.rect, v.rect);
            assert!(a / (area(u.rect) + area(v.rect) - a) < 0.8)
        }
    }
}
