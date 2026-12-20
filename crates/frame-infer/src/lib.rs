pub type Features = [f64; 6];
pub const BASE: Features = [0.15, 0.28, 0.17, 0.12, 0.13, 0.15];
pub fn score(features: Features, model: Option<Features>) -> f64 {
    let weights = model
        .filter(|w| w.iter().all(|x| x.is_finite() && x.abs() < 100.))
        .unwrap_or(BASE);
    features.iter().zip(weights).map(|(v, w)| v * w).sum()
}
#[test]
fn fallback() {
    assert_eq!(score(BASE, None), score(BASE, Some([f64::NAN; 6])))
}

/// 14 inputs, eight tanh units, linear output. Hidden rows, biases, output.
pub fn rank(x: [f64; 14], weights: &[f32; 128]) -> f64 {
    let mut y = 0f32;
    for i in 0..8 {
        let mut z = weights[112 + i];
        for (j, v) in x.iter().enumerate() {
            z += *v as f32 * weights[i * 14 + j];
        }
        y += z.tanh() * weights[120 + i];
    }
    y as f64
}
#[test]
fn layout() {
    let mut w = [0.; 128];
    w[0] = 1.;
    w[112] = 1.;
    w[120] = 2.;
    assert!((rank([1.; 14], &w) - 2. * 2f64.tanh()).abs() < 1e-6);
}
