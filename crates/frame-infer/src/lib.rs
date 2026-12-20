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
