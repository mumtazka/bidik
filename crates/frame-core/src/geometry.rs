// Coordinates are normalized within a common CameraX ViewPort.
// Preview dimensions are pixels, independent of the analysis raster.
#[derive(Clone, Copy)]
pub struct Display {
    pub offset: [f64; 2],
    pub extent: [f64; 2],
    pub mirror: bool,
    pub turns: u8,
}
impl Display {
    pub fn fit(source: [f64; 2], screen: [f64; 2], mirror: bool, turns: u8) -> Option<Self> {
        if !source
            .iter()
            .chain(screen.iter())
            .all(|v| v.is_finite() && *v > 0.)
        {
            return None;
        }
        let [w, h] = if turns % 2 == 1 {
            [source[1], source[0]]
        } else {
            source
        };
        let s = (screen[0] / w).min(screen[1] / h);
        Some(Self {
            offset: [(screen[0] - w * s) / 2., (screen[1] - h * s) / 2.],
            extent: [w * s, h * s],
            mirror,
            turns: turns % 4,
        })
    }
    fn rotate(mut p: [f64; 2], n: u8) -> [f64; 2] {
        for _ in 0..n {
            p = [1. - p[1], p[0]]
        }
        p
    }
    pub fn project(self, p: [f64; 2]) -> [f64; 2] {
        let [x, y] = Self::rotate(p, self.turns);
        [
            self.offset[0] + (if self.mirror { 1. - x } else { x }) * self.extent[0],
            self.offset[1] + y * self.extent[1],
        ]
    }
    pub fn touch(self, [x, y]: [f64; 2]) -> Option<[f64; 2]> {
        let x = (x - self.offset[0]) / self.extent[0];
        let y = (y - self.offset[1]) / self.extent[1];
        if !(-1e-12..=1.000000000001).contains(&x) || !(-1e-12..=1.000000000001).contains(&y) {
            return None;
        }
        let (x, y) = (x.clamp(0., 1.), y.clamp(0., 1.));
        Some(Self::rotate(
            [if self.mirror { 1. - x } else { x }, y],
            4 - self.turns,
        ))
    }
}
pub fn raster([x, y, r, b]: super::Rect, [w, h]: [u32; 2], [a, c]: [u32; 2]) -> Option<[u32; 4]> {
    if !super::valid([x, y, r, b]) || a == 0 || c == 0 {
        return None;
    }
    let m =
        (((r - x) * w as f64 / a as f64).min((b - y) * h as f64 / c as f64) + 1e-9).floor() as u32;
    if m == 0 {
        return None;
    }
    let (l, t) = ((x * w as f64).floor() as u32, (y * h as f64).floor() as u32);
    Some([l, t, l + m * a, t + m * c])
}
#[test]
fn roundtrip() {
    for n in 0..4 {
        for mirror in [true, false] {
            let d = Display::fit([321., 239.], [1080., 2400.], mirror, n).unwrap();
            assert!(d.touch([0., 0.]).is_none());
            for i in 1..1001 {
                let p = [i as f64 / 1001., (i * 213 % 997) as f64 / 997.];
                let q = d.touch(d.project(p)).unwrap();
                assert!((p[0] - q[0]).abs() + (p[1] - q[1]).abs() < 1e-12);
            }
        }
    }
    for i in 30..1500 {
        let [x, y, r, b] = raster([0.1, 0.3, 1., 1.], [i, 239], [3, 4]).unwrap();
        assert!(r <= i && b <= 239 && (r - x) * 4 == (b - y) * 3);
    }
}
