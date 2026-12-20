// Stateless JNI. Kotlin owns each generation and its two bounded luma arrays.
// No borrowed memory, global handles or worker threads survive a call.
use frame_core::Scene;
use frame_tracking::{Dwell, Frame, Motion};
use jni::{
    objects::{JByteArray, JByteBuffer, JFloatArray, JIntArray, JObject},
    sys::{jbyteArray, jfloatArray},
    JNIEnv,
};
use std::panic::{catch_unwind, AssertUnwindSafe};
fn sample(data: &[u8], m: [i32; 11]) -> Option<Vec<u8>> {
    let [width, height, row, pixel, l, t, r, b, angle, w, h] = m;
    if !(1..=16384).contains(&width)
        || !(1..=16384).contains(&height)
        || !(1..=65536).contains(&row)
        || !(1..=4).contains(&pixel)
        || row < (width - 1) * pixel + 1
        || l < 0
        || t < 0
        || r > width
        || b > height
        || l >= r
        || t >= b
        || !(40..=640).contains(&w)
        || !(40..=640).contains(&h)
    {
        return None;
    }
    let mut out = Vec::with_capacity((w * h) as usize);
    for j in 0..h {
        for i in 0..w {
            let (x, y) = match angle {
                0 => (i * (r - l) / w, j * (b - t) / h),
                90 => (j * (r - l) / h, b - t - 1 - i * (b - t) / w),
                180 => (r - l - 1 - i * (r - l) / w, b - t - 1 - j * (b - t) / h),
                270 => (r - l - 1 - j * (r - l) / h, i * (b - t) / w),
                _ => return None,
            };
            out.push(*data.get(((y + t) * row + (x + l) * pixel) as usize)?)
        }
    }
    Some(out)
}
#[no_mangle]
pub extern "system" fn Java_dev_bidik_camera_Native_luma(
    env: JNIEnv,
    _: JObject,
    buf: JByteBuffer,
    meta: JIntArray,
) -> jbyteArray {
    catch_unwind(AssertUnwindSafe(|| {
        let mut m = [0; 11];
        env.get_int_array_region(&meta, 0, &mut m).ok()?;
        let len = env.get_direct_buffer_capacity(&buf).ok()?;
        let ptr = env.get_direct_buffer_address(&buf).ok()?;
        if ptr.is_null() || len > isize::MAX as usize {
            return None;
        }
        // SAFETY: direct slice is pinned by Java local reference during this call.
        // Caller owns open ImageProxy until return. UV planes are never accessed.
        let data = unsafe { std::slice::from_raw_parts(ptr, len) };
        Some(
            env.byte_array_from_slice(&sample(data, m)?)
                .ok()?
                .into_raw(),
        )
    }))
    .ok()
    .flatten()
    .unwrap_or_default()
}
#[no_mangle]
pub extern "system" fn Java_dev_bidik_camera_Native_scan(
    env: JNIEnv,
    _: JObject,
    image: JByteArray,
    w: i32,
    h: i32,
    subject: JFloatArray,
    weights: JFloatArray,
) -> jfloatArray {
    catch_unwind(AssertUnwindSafe(|| {
        let mut box_ = [0.; 4];
        let mut subjects = vec![];
        if env.get_array_length(&subject).ok()? == 4 {
            env.get_float_array_region(&subject, 0, &mut box_).ok()?;
            subjects.push(box_.map(f64::from))
        }
        let mut model = [0.; 6];
        let model = if env.get_array_length(&weights).ok()? == 6 {
            env.get_float_array_region(&weights, 0, &mut model).ok()?;
            Some(model.map(f64::from))
        } else {
            None
        };
        let s = Scene::new(&env.convert_byte_array(image).ok()?, w as usize, h as usize)?;
        let (_, p) = s.propose(w as f64 / h as f64, &subjects, model);
        let v: Vec<_> = p
            .into_iter()
            .flat_map(|p| p.rect.map(|x| x as f32))
            .collect();
        let out = env.new_float_array(v.len() as i32).ok()?;
        env.set_float_array_region(&out, 0, &v).ok()?;
        Some(out.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or_default()
}
#[no_mangle]
pub extern "system" fn Java_dev_bidik_camera_Native_track(
    env: JNIEnv,
    _: JObject,
    reference: JByteArray,
    old: JByteArray,
    new: JByteArray,
    w: i32,
    h: i32,
    state: JFloatArray,
) -> jfloatArray {
    catch_unwind(AssertUnwindSafe(|| {
        let frame = |arr| {
            Some(Frame {
                data: env.convert_byte_array(arr).ok()?,
                w: w as usize,
                h: h as usize,
            })
        };
        let current = frame(new)?;
        let (step, n, rms) = frame(old)?.estimate(&current)?;
        let mut s = [0.; 8];
        env.get_float_array_region(&state, 0, &mut s).ok()?;
        let [a, b, x, y, l, t, r, bot] = s;
        let m = Motion { a, b, x, y }.then(step);
        if !frame(reference)?.agrees(&current, m, [l, t, r, bot]) {
            return None;
        }
        let (w, h) = (w as f32, h as f32);
        let project = |x, y| {
            let p = m.map((x * w, y * h));
            [p.0 / w, p.1 / h]
        };
        let [cx, cy] = project((l + r) / 2., (t + bot) / 2.);
        if !(0.0..=1.).contains(&cx) || !(0.0..=1.).contains(&cy) {
            return None;
        }
        let steady =
            step.x.hypot(step.y) < 1.6 && (step.a - 1.).abs() < 0.008 && step.b.abs() < 0.008;
        let d = Dwell::default().guide(
            0,
            (cx - 0.5, cy - 0.5),
            m.scale() * (r - l),
            m.b.atan2(m.a).to_degrees(),
            steady,
        );
        let mut v = vec![
            m.a,
            m.b,
            m.x,
            m.y,
            d as f32,
            f32::from(steady),
            n as f32,
            rms,
        ];
        for p in [
            project(l, t),
            project(r, t),
            project(r, bot),
            project(l, bot),
        ] {
            v.extend(p)
        }
        let out = env.new_float_array(v.len() as i32).ok()?;
        env.set_float_array_region(&out, 0, &v).ok()?;
        Some(out.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or_default()
}
#[test]
fn stride() {
    let mut p = [0; 4000];
    p[101] = 17;
    p[140] = 21;
    let mut m = [41, 41, 100, 1, 1, 1, 41, 41, 0, 40, 40];
    assert!(sample(&p, m).is_none());
    let mut q = p.to_vec();
    q.resize(4100, 0);
    assert_eq!(sample(&q, m).unwrap()[0], 17);
    m[8] = 90;
    assert_eq!(sample(&q, m).unwrap()[1599], 21);
    m[3] = 2;
    assert!(sample(&q, m).is_some());
    m[2] = i32::MAX;
    assert!(sample(&q, m).is_none());
}
