use super::faces::Cascade;
use super::{Proposal, Rect, Scene, FULL};
const GRID: usize = 48;
pub struct Vision {
    pub candidates: Vec<Proposal>,
    pub features: Vec<[f64; 30]>,
    pub faces: Vec<Rect>,
    pub confidence: f64,
}
impl Scene {
    pub fn vision(
        &self,
        data: &[u8],
        ratio: f64,
        subjects: &[Rect],
        weights: &[f32; 512],
        detector: Option<&Cascade>,
    ) -> Option<Vision> {
        if data.len() != self.w * self.h
            || weights.iter().any(|v| !v.is_finite() || v.abs() > 1000.)
        {
            return None;
        }
        let faces = detector
            .map(|c| c.detect(data, self.w, self.h))
            .unwrap_or_default();
        let mut regions = subjects.to_vec();
        if subjects.is_empty() {
            for &[l, t, r, b] in &faces {
                let margin = (b - t) * 0.18;
                regions.push([
                    (l - margin / 2.).max(0.),
                    (t - margin).max(0.),
                    (r + margin / 2.).min(1.),
                    (b + margin / 2.).min(1.),
                ]);
            }
        }
        let mut candidates = self.candidates(ratio, &regions, None);
        if candidates.is_empty() && !regions.is_empty() && subjects.is_empty() {
            // No safe crop exists for this aspect ratio.
            return Some(Vision {
                candidates,
                features: vec![],
                faces,
                confidence: 0.,
            });
        }
        // One shared 192 x 192 luma pass. Four contrast-normalized patch
        // projections learned from training scenes, followed by absolute activation.
        let mut cells = Vec::with_capacity(GRID * GRID);
        let mut total = [0.; 4];
        for j in 0..GRID {
            for i in 0..GRID {
                let mut patch = [0f32; 16];
                for (k, v) in patch.iter_mut().enumerate() {
                    let x = (4 * i + k % 4) * self.w / 192;
                    let y = (4 * j + k / 4) * self.h / 192;
                    *v = data[y * self.w + x] as f32 / 255.;
                }
                let mean = patch.iter().sum::<f32>() / 16.;
                let mut response = [0.; 4];
                for (k, filter) in weights[..64].as_chunks::<16>().0.iter().enumerate() {
                    response[k] = patch
                        .iter()
                        .zip(filter)
                        .map(|(p, w)| (p - mean) * w)
                        .sum::<f32>()
                        .abs() as f64;
                    total[k] += response[k];
                }
                cells.push((response, mean as f64));
            }
        }
        let mut features = Vec::with_capacity(candidates.len());
        for p in &mut candidates {
            let mut f = [0.; 30];
            f[..14].copy_from_slice(&self.context(p, &regions));
            let [x, y, r, b] = p.rect;
            let mut inside = [0.; 4];
            let mut center = [0.; 4];
            let (mut n, mut nc) = (0usize, 0usize);
            let (mut difference, mut diagonal, mut horizon, mut edge, mut mass) =
                (0., 0., 0., 0., 0.);
            let idx = |v: f64| (v * GRID as f64).round() as usize;
            let (l, t, right, bottom) = (idx(x), idx(y), idx(r), idx(b));
            for j in t..bottom {
                for i in l..right {
                    let (a, lum) = cells[j * GRID + i];
                    let u = (i as f64 + 0.5 - l as f64) / (right - l) as f64;
                    let v = (j as f64 + 0.5 - t as f64) / (bottom - t) as f64;
                    let inner = (u - 0.5).abs() < 0.25 && (v - 0.5).abs() < 0.25;
                    n += 1;
                    nc += usize::from(inner);
                    difference += (lum - cells[j * GRID + right + l - i - 1].1).abs();
                    for k in 0..4 {
                        inside[k] += a[k];
                        if inner {
                            center[k] += a[k];
                        }
                    }
                    let energy = a.iter().sum::<f64>();
                    mass += energy;
                    if (u - v).abs().min((1. - u - v).abs()) < 0.07 {
                        diagonal += energy
                    }
                    if u.min(v).min(1. - u).min(1. - v) < 0.06 {
                        edge += energy
                    }
                    if j > t && ((v - 1. / 3.).abs().min((v - 2. / 3.).abs())) < 0.08 {
                        horizon += (lum - cells[(j - 1) * GRID + i].1).abs()
                    }
                }
            }
            for k in 0..4 {
                f[14 + k] = inside[k] / n.max(1) as f64;
                f[18 + k] = if n == cells.len() {
                    f[14 + k]
                } else {
                    (total[k] - inside[k]) / (cells.len() - n) as f64
                };
                f[22 + k] = center[k] / nc.max(1) as f64;
            }
            f[26] = 1. - difference / n.max(1) as f64;
            f[27] = diagonal / mass.max(1e-8);
            f[28] = horizon / n.max(1) as f64;
            f[29] = edge / mass.max(1e-8);
            let mut score = 0f32;
            for unit in weights[64..].as_chunks::<32>().0 {
                let z = f
                    .iter()
                    .zip(unit)
                    .fold(unit[30], |s, (a, b)| s + *a as f32 * b);
                score += z.tanh() * unit[31];
            }
            p.score = score as f64;
            if !regions.is_empty() {
                p.score += 0.8 * (f[11] + f[12] + f[13] - 3.) + 0.1 * f[5];
            }
            features.push(f);
        }
        let best = candidates
            .iter()
            .map(|p| p.score)
            .fold(f64::NEG_INFINITY, f64::max);
        let confidence = candidates
            .iter()
            .find(|p| p.rect == FULL)
            .map(|p| best - p.score)
            .unwrap_or(0.);
        Some(Vision {
            candidates,
            features,
            faces,
            confidence,
        })
    }
    pub fn choose_vision(&self, vision: Vision) -> (&'static str, Vec<Proposal>) {
        self.select(vision.candidates)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bounds_manual_priority_and_validation() {
        let image: Vec<_> = (0..99 * 72).map(|x| (x * 17) as u8).collect();
        let scene = Scene::new(&image, 99, 72).unwrap();
        let subjects = [[0.05, 0.07, 0.27, 0.53], [0.63, 0.1, 0.93, 0.56]];
        let mut weights = [0.2; 512];
        let cascade =
            Cascade::load(include_bytes!("../../../app/src/vision/assets/face.bin")).unwrap();
        let result = scene
            .vision(&image, 99. / 72., &subjects, &weights, Some(&cascade))
            .unwrap();
        assert!(!result.candidates.is_empty());
        assert!(result.features.iter().flatten().all(|x| x.is_finite()));
        for p in result.candidates {
            assert!(super::super::safe(p.rect, &subjects));
        }
        assert!(scene
            .vision(&image[..50], 1., &[], &weights, None)
            .is_none());
        weights[51] = f32::NAN;
        assert!(scene.vision(&image, 1., &[], &weights, None).is_none());
    }

    #[test]
    fn learned_features_react_to_content() {
        let mut weights = [0.; 512];
        weights[0] = 1.;
        weights[64 + 14] = 1.;
        weights[64 + 31] = 1.;
        let response = |image: &[u8]| {
            let scene = Scene::new(image, 192, 192).unwrap();
            let v = scene.vision(image, 1., &[], &weights, None).unwrap();
            v.candidates[0].score
        };
        assert_eq!(response(&vec![0; 192 * 192]), 0.);
        let stripes: Vec<_> = (0..192 * 192)
            .map(|x| if x % 2 == 0 { 0 } else { 255 })
            .collect();
        assert!(response(&stripes) > 0.4);
    }
}
