use frame_core::Scene;
use std::time::Instant;
fn main() {
    let asset: serde_json::Value =
        serde_json::from_str(include_str!("../../../app/src/main/assets/rank8.json")).unwrap();
    let net: [f32; 128] = serde_json::from_value::<Vec<f32>>(asset["weights"].clone())
        .unwrap()
        .try_into()
        .unwrap();
    let mut times = [Vec::new(), Vec::new(), Vec::new()];
    for i in [824, 21, 43, 66, 81, 809, 800, 805, 803, 818, 822, 834] {
        let img = image::open(format!("models/cc0/{i}.jpg"))
            .unwrap()
            .resize_to_fill(320, 240, image::imageops::FilterType::Triangle)
            .to_luma8();
        for _ in 0..100 {
            for (mode, series) in times.iter_mut().enumerate() {
                let start = Instant::now();
                let s = Scene::new(&img, 320, 240).unwrap();
                let p = match mode {
                    0 => s.propose(4. / 3., &[], None),
                    1 => s.recommend(4. / 3., &[], None),
                    _ => s.recommend(4. / 3., &[], Some(&net)),
                };
                std::hint::black_box(p);
                series.push(start.elapsed().as_secs_f64() * 1e3);
            }
        }
    }
    for (label, mut t) in ["1.0", "context", "rank8"].into_iter().zip(times) {
        t.sort_by(f64::total_cmp);
        println!(
            "{label} n={} p50={:.4} p95={:.4} p99={:.4} ms",
            t.len(),
            t[599],
            t[1139],
            t[1187]
        );
    }
}
