use frame_tracking::{Frame, Motion};
fn main() {
    let src = std::env::args()
        .nth(1)
        .map(|s| std::fs::read(s).unwrap())
        .unwrap_or_else(|| {
            (0..76800)
                .map(|i| {
                    let k = ((i / 320 / 4 * 80 + i % 320 / 4) as u32).wrapping_mul(2654435761);
                    (k ^ (k >> 15)) as u8
                })
                .collect()
        });
    assert_eq!(src.len(), 76800);
    println!("scenario,p50_ms,p95_ms,losses_30,corner_error_px,drift_10px,reacquired,recovery_ms");
    for (label, a, b, x, y) in [
        ("still", 1., 0., 0., 0.),
        ("translation", 1., 0., 5., -3.),
        ("rotation", 1., 0.035, 4., -5.),
        ("zoom", 1.04, 0., -6., -5.),
        ("fast", 1., 0., 21., -12.),
        ("occlusion", 1., 0., 0., 0.),
        ("dark", 1., 0., 4., -2.),
        ("combined", 1.025, 0.035, 14., -10.),
        ("blur", 1., 0., 4., -2.),
        ("flat", 1., 0., 0., 0.),
        ("cut", 1., 0., 0., 0.),
    ] {
        let gt = Motion { a, b, x, y };
        let make = |next: bool| Frame {
            w: 320,
            h: 240,
            data: (0..76800)
                .map(|i| {
                    let (u, v) = ((i % 320) as f32 - x, (i / 320) as f32 - y);
                    let j = ((a * u + b * v) / (a * a + b * b)).round() as i32;
                    let k = ((a * v - b * u) / (a * a + b * b)).round() as i32;
                    let z = if !next {
                        src[i]
                    } else if !(0..320).contains(&j) || !(0..240).contains(&k) {
                        0
                    } else {
                        src[(k * 320 + j) as usize]
                    };
                    match label {
                        "flat" => 120,
                        "blur" if next && (2..318).contains(&j) && (0..240).contains(&k) => {
                            let index = (k * 320 + j) as usize;
                            (src[index - 2..=index + 2]
                                .iter()
                                .map(|&v| u16::from(v))
                                .sum::<u16>()
                                / 5) as u8
                        }
                        "dark" => z / 4,
                        "cut" if next => src[76799 - i],
                        "occlusion" if next && (60..260).contains(&(i % 320)) => 100,
                        _ => z,
                    }
                })
                .collect(),
        };
        let (f, g) = (make(false), make(true));
        let track = |p: &Frame, q: &Frame| {
            p.estimate(q)
                .map(|v| v.0)
                .filter(|m| p.agrees(q, *m, [0.2, 0.2, 0.8, 0.8]))
        };
        let mut ms = vec![];
        let mut losses = 0;
        for _ in 0..30 {
            let t = std::time::Instant::now();
            if track(&f, &g).is_none() {
                losses += 1
            }
            ms.push(t.elapsed().as_secs_f64() * 1000.);
        }
        ms.sort_by(f64::total_cmp);
        let err = |m: Motion, n: Motion| {
            [(0., 0.), (320., 0.), (320., 240.), (0., 240.)]
                .into_iter()
                .map(|p| {
                    let (u, v) = m.map(p);
                    let (x, y) = n.map(p);
                    (u - x).hypot(v - y)
                })
                .fold(0., f32::max)
        };
        let e = track(&f, &g)
            .map(|m| err(m, gt).to_string())
            .unwrap_or_default();
        let drift = track(&f, &g)
            .zip(track(&g, &f))
            .map(|(m, n)| {
                err(
                    (0..5).fold(Motion::ID, |v, _| v.then(m).then(n)),
                    Motion::ID,
                )
                .to_string()
            })
            .unwrap_or_default();
        // Reacquire from the original keyframe after an opaque obstruction.
        let mut shifted = Frame {
            w: f.w,
            h: f.h,
            data: vec![0; f.data.len()],
        };
        for (dst, row) in shifted.data.chunks_mut(f.w).zip(f.data.chunks(f.w)) {
            dst[9..].copy_from_slice(&row[..f.w - 9]);
        }
        let t = std::time::Instant::now();
        let recovered = track(&f, &shifted).is_some_and(|m| {
            err(
                m,
                Motion {
                    x: 9.,
                    ..Motion::ID
                },
            ) < 2.
        });
        println!(
            "{label},{:.4},{:.4},{losses},{e},{drift},{recovered},{:.4}",
            ms[14],
            ms[28],
            t.elapsed().as_secs_f64() * 1000.
        );
    }
}
