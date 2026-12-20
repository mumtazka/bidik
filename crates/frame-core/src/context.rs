use super::*;
impl Scene {
    pub fn context(&self, p: &Proposal, subjects: &[Rect]) -> [f64; 14] {
        let [x, y, r, b] = p.rect;
        let (w, h) = (r - x, b - y);
        let [keep, density, edge, balance, size, placement] = p.features;
        let avg = self.sum(p.rect).max(1.) / 16.;
        let (mut quiet, mut mx, mut my, mut mass, mut peak, mut rim) = (0., 0., 0., 0., 0f64, 0.);
        for j in 0..4 {
            for i in 0..4 {
                let l = x + w * i as f64 / 4.;
                let t = y + h * j as f64 / 4.;
                let q = self.sum([l, t, l + w / 4., t + h / 4.]) / avg;
                quiet += (1. - q * 2.).max(0.) / 16.;
                peak = peak.max(q);
                if i == 0 || i == 3 || j == 0 || j == 3 {
                    rim += q / 16.
                }
                let v = (q - 0.65).max(0.);
                mx += v * (i as f64 + 0.5) / 4.;
                my += v * (j as f64 + 0.5) / 4.;
                mass += v;
            }
        }
        let cx = mx / mass.max(0.001);
        let cy = my / mass.max(0.001);
        let center = 1. - (cx - 0.5).hypot(cy - 0.5);
        let thirds = 1. - ((cx - 0.5).abs() - 1. / 6.).abs() - ((cy - 0.5).abs() - 1. / 6.).abs();
        let (mut head, mut foot, mut side) = (1f64, 1f64, 1f64);
        for &[l, t, rr, bb] in subjects {
            let top = (t - y) / h;
            head = head.min((top / 0.08).clamp(0., 1.) * (1. - (top - 0.2).max(0.)));
            foot = foot.min(((b - bb) / h * 20.).clamp(0., 1.));
            side = side.min(((l - x).min(r - rr) / w * 14.).clamp(0., 1.));
        }
        [
            keep,
            density,
            edge,
            balance,
            size,
            placement,
            quiet,
            center,
            thirds,
            peak.min(8.) / 8.,
            1. - rim,
            head,
            foot,
            side,
        ]
    }
    pub fn candidates(
        &self,
        ratio: f64,
        subjects: &[Rect],
        net: Option<&[f32; 128]>,
    ) -> Vec<Proposal> {
        let mut ps = self.generate(ratio, subjects, None, true);
        // An isolated silhouette with a clean surround is vulnerable to density-only zoom.
        // Preserve its edge mass, even when the user has not supplied a box.
        let isolated = self.sum([0.035, 0.035, 0.965, 0.965]) > 0.99 * self.sum(FULL);
        if isolated && ps.iter().any(|p| p.rect == FULL) {
            ps.retain(|p| {
                let [x, y, r, b] = p.rect;
                p.rect == FULL
                    || self.sum([
                        x + 0.03 * (r - x),
                        y + 0.03 * (b - y),
                        r - 0.03 * (r - x),
                        b - 0.03 * (b - y),
                    ]) >= 0.985 * self.sum(FULL)
            });
        }
        for p in &mut ps {
            let f = self.context(p, subjects);
            let [keep, density, edge, balance, size, placement, quiet, center, thirds, _, inner, head, foot, side] =
                f;
            // Reward concentrated detail only when the surrounding context survives.
            let h = 0.14 * keep
                + 0.32 * density.min(0.58)
                + 0.22 * edge
                + 0.07 * balance
                + 0.14 * size
                + 0.12 * placement
                + 0.08 * center
                + 0.08 * thirds
                + 0.08 * inner
                - 0.09 * (quiet - 0.23).abs()
                + 0.09 * head
                + 0.06 * foot
                + 0.05 * side
                - 0.3 * (0.65 - keep).max(0.);
            p.score = if let Some(weights) = net {
                frame_infer::rank(f, weights) + 0.8 * (head + foot + side - 3.)
            } else {
                h
            };
        }
        ps
    }
    pub fn recommend(
        &self,
        ratio: f64,
        subjects: &[Rect],
        net: Option<&[f32; 128]>,
    ) -> (&'static str, Vec<Proposal>) {
        self.select(self.candidates(ratio, subjects, net))
    }
}
#[test]
fn margins() {
    let s = Scene::new(
        &(0..76800).map(|x| (x * 37) as u8).collect::<Vec<_>>(),
        320,
        240,
    )
    .unwrap();
    let q = [[0.3, 0.12, 0.65, 0.86]];
    let ps = s.candidates(4. / 3., &q, None);
    assert!(ps.len() > 1);
    for p in ps {
        assert!(overlap(p.rect, q[0]) >= area(q[0]) - 1e-9);
        assert!(s.context(&p, &q).iter().all(|x| x.is_finite()));
    }
}
