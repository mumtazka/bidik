use frame_tracking::{Frame, Motion};

#[test]
fn four_axis_replay_returns_to_anchor() {
    for (name, data) in [
        (
            "street",
            include_bytes!("../../../app/src/androidTest/assets/street.y").as_slice(),
        ),
        (
            "food",
            include_bytes!("../../../app/src/androidTest/assets/food.y").as_slice(),
        ),
    ] {
        let w = 320;
        let h = data.len() / w;
        let anchor = Frame {
            data: data.to_vec(),
            w,
            h,
        };
        let mut last = Frame {
            data: data.to_vec(),
            w,
            h,
        };
        let mut total = Motion::ID;
        let center = (w as f32 / 2., h as f32 / 2.);
        let mut errors = Vec::new();
        for (dx, dy) in [(1, 0), (-1, 0), (0, 1), (0, -1)] {
            for step in [6, 12, 18, 24, 18, 12, 6, 0] {
                let (x, y) = (dx * step, dy * step);
                // A pan to the right shifts the projected image to the left.
                let mut image = Frame {
                    data: vec![0; data.len()],
                    w,
                    h,
                };
                for (k, pixel) in image.data.iter_mut().enumerate() {
                    let u = (k % w) as i32 + x;
                    let v = (k / w) as i32 + y;
                    if (0..w as i32).contains(&u) && (0..h as i32).contains(&v) {
                        *pixel = data[u as usize + v as usize * w];
                    }
                }
                let (motion, _, _) = last.estimate(&image).expect("track");
                total = total.then(motion);
                assert!(anchor.agrees(&image, total, [0.25, 0.25, 0.75, 0.75]));
                let p = total.map(center);
                let err = (p.0 - center.0 + x as f32).hypot(p.1 - center.1 + y as f32);
                errors.push(err);
                last = image;
            }
        }
        let drift = *errors.last().unwrap();
        errors.sort_by(f32::total_cmp);
        println!(
            "{name}: 32 frames, center p95={} px max={} px final drift={drift} px",
            errors[30], errors[31]
        );
        assert!(errors[31] < 1.0);
    }
}
