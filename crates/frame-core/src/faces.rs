// Scale the image, never round individual Haar rectangles. 22x22 normalization
// excludes a one pixel border in the trained 24x24 detector window.
use super::Rect;
struct Weak {
    threshold: f32,
    votes: [f32; 2],
    regions: [[u8; 5]; 3],
}
pub struct Cascade(Vec<(f32, Vec<Weak>)>);
impl Cascade {
    pub fn load(mut bytes: &[u8]) -> Option<Self> {
        fn read<const N: usize>(s: &mut &[u8]) -> Option<[u8; N]> {
            let (a, b) = s.split_first_chunk::<N>()?;
            *s = b;
            Some(*a)
        }
        fn number(s: &mut &[u8]) -> Option<f32> {
            let x = f32::from_le_bytes(read(s)?);
            x.is_finite().then_some(x)
        }
        let mut stages = Vec::new();
        for _ in 0..25 {
            let count = u16::from_le_bytes(read(&mut bytes)?);
            if !(1..=211).contains(&count) {
                return None;
            }
            let limit = number(&mut bytes)?;
            let mut trees = Vec::new();
            for _ in 0..count {
                let threshold = number(&mut bytes)?;
                let votes = [number(&mut bytes)?, number(&mut bytes)?];
                let [n] = read(&mut bytes)?;
                if !(2..=3).contains(&n) {
                    return None;
                }
                let mut regions = [[0; 5]; 3];
                for r in regions.iter_mut().take(n as usize) {
                    *r = read(&mut bytes)?;
                    if r[0].checked_add(r[2])? > 24 || r[1].checked_add(r[3])? > 24 {
                        return None;
                    }
                }
                trees.push(Weak {
                    threshold,
                    votes,
                    regions,
                });
            }
            stages.push((limit, trees));
        }
        bytes.is_empty().then_some(Self(stages))
    }
    pub fn detect(&self, data: &[u8], w: usize, h: usize) -> Vec<Rect> {
        if w.checked_mul(h) != Some(data.len()) || w.max(h) > 640 {
            return vec![];
        }
        let mut groups: Vec<(Rect, usize)> = vec![];
        let mut integral = vec![0i64; (w + 1) * (h + 1)];
        let mut squared = integral.clone();
        let mut scale = 1f64;
        while h.min(w) as f64 >= 24. * scale {
            let width = (w as f64 / scale) as usize;
            let height = (h as f64 / scale) as usize;
            let stride = width + 1;
            for y in 0..height {
                let mut sum = 0;
                let mut sum2 = 0;
                for x in 0..width {
                    let val = data[(y * h / height) * w + x * w / width] as i64;
                    sum += val;
                    sum2 += val * val;
                    let idx = y * stride + x + 1;
                    integral[idx + stride] = integral[idx] + sum;
                    squared[idx + stride] = squared[idx] + sum2;
                }
            }
            let rect = |a: &[i64], i: usize, dx: usize, dy: usize| {
                a[i] + a[i + dx + dy * stride] - a[i + dx] - a[i + dy * stride]
            };
            for y in (0..=height - 24).step_by(2) {
                'window: for x in (0..=width - 24).step_by(2) {
                    let origin = y * stride + x;
                    let i = origin + 1 + stride;
                    let mean = rect(&integral, i, 22, 22);
                    let norm = ((484 * rect(&squared, i, 22, 22) - mean * mean) as f32).sqrt();
                    if norm < 484. * 6. {
                        continue;
                    }
                    for (limit, trees) in &self.0 {
                        let mut score = 0.;
                        for tree in trees {
                            let mut sum = 0i64;
                            for [u, v, a, b, k] in tree.regions {
                                if k == 0 {
                                    break;
                                }
                                sum += (k as i8 as i64)
                                    * rect(
                                        &integral,
                                        origin + u as usize + v as usize * stride,
                                        a as usize,
                                        b as usize,
                                    );
                            }
                            score += tree.votes[usize::from(sum as f32 >= tree.threshold * norm)];
                        }
                        if score < *limit {
                            continue 'window;
                        }
                    }
                    let region = [
                        x as f64 / width as f64,
                        y as f64 / height as f64,
                        (x + 24) as f64 / width as f64,
                        (y + 24) as f64 / height as f64,
                    ];
                    if let Some((old, count)) = groups.iter_mut().find(|(r, _)| {
                        super::overlap(*r, region) > 0.31 * (super::area(*r) + super::area(region))
                    }) {
                        *count += 1;
                        for i in 0..4 {
                            old[i] += (region[i] - old[i]) / (*count as f64);
                        }
                    } else {
                        groups.push((region, 1))
                    }
                }
            }
            scale *= 1.16;
        }
        groups.sort_by_key(|(_, n)| std::cmp::Reverse(*n));
        groups
            .into_iter()
            .filter(|(_, n)| *n >= 3)
            .take(8)
            .map(|(r, _)| r)
            .collect()
    }
}
#[test]
fn malformed_cascade() {
    assert!(Cascade::load(&[0; 100]).is_none())
}
