use frame_core::*;
use serde_json::json;
fn main() -> Result<(), Box<dyn std::error::Error>> {
    let args: Vec<_> = std::env::args().collect();
    let arg = |k: &str| {
        args.iter()
            .position(|s| s == k)
            .and_then(|i| args.get(i + 1))
    };
    let img = image::open(arg("--input").ok_or("input")?)?.to_luma8();
    let (w, h) = (img.width(), img.height());
    let scene = Scene::new(&img, w as usize, h as usize).ok_or("dimensions")?;
    let (a, b) = arg("--ratio")
        .ok_or("ratio")?
        .split_once(':')
        .ok_or("W:H")?;
    let (a, b) = (a.parse::<u32>()?, b.parse::<u32>()?);
    if a == 0 || b == 0 {
        return Err("ratio".into());
    }
    let parse = |s: &String| -> Result<Rect, &str> {
        s.split(',')
            .map(|v| v.parse().map_err(|_| "number"))
            .collect::<Result<Vec<_>, _>>()?
            .try_into()
            .map_err(|_| "rect")
    };
    let subjects: Vec<_> = arg("--subject")
        .map(parse)
        .transpose()?
        .into_iter()
        .collect();
    if !subjects.iter().all(|s| valid(*s)) {
        return Err("subject".into());
    }
    let model = arg("--model")
        .and_then(|f| std::fs::read_to_string(f).ok())
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .filter(|v| v["schema"] == 1)
        .and_then(|v| serde_json::from_value::<[f64; 6]>(v["weights"].clone()).ok())
        .filter(|v| v.iter().all(|x| x.abs() < 100.));
    let (status, ps) = scene.propose(a as f64 / b as f64, &subjects, model);
    let features = arg("--features")
        .map(parse)
        .transpose()?
        .and_then(|r| scene.features(r, &subjects));
    let result = json!({"status":status,"engine":if model.is_some(){"linear"}else{"heuristic"},"features":features,"proposals":ps.iter().map(|p|json!({"rect":p.rect,"score":p.score,"features":p.features})).collect::<Vec<_>>()});
    std::fs::write(arg("--json").ok_or("json")?, result.to_string())?;
    Ok(())
}
