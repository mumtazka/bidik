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
    if let Some(cap) = arg("--compose") {
        if a as u64 * h as u64 != b as u64 * w as u64 {
            return Err("mask before compose".into());
        }
        let start = std::time::Instant::now();
        let mut protected = subjects.clone();
        if let Some(path) = arg("--faces") {
            let detector = faces::Cascade::load(&std::fs::read(path)?).ok_or("face model")?;
            protected.extend(detector.detect(&img, w as usize, h as usize));
        }
        let views = scene.compose(&img, &protected, cap.parse()?);
        let elapsed = start.elapsed().as_micros();
        let best = views.first().ok_or("invalid zoom")?;
        let result = json!({"engine":"compose","compute_us":elapsed,"protected":protected,"status":if *best==FULL{"KEEP"}else{"SELECT"},"views":views});
        std::fs::write(arg("--json").ok_or("json")?, result.to_string())?;
        return Ok(());
    }
    let model = arg("--model")
        .and_then(|f| std::fs::read_to_string(f).ok())
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .filter(|v| v["schema"] == 1)
        .and_then(|v| serde_json::from_value::<[f64; 6]>(v["weights"].clone()).ok())
        .filter(|v| v.iter().all(|x| x.abs() < 100.));
    let net = arg("--network")
        .map(|path| -> Result<[f32; 128], Box<dyn std::error::Error>> {
            let obj: serde_json::Value = serde_json::from_slice(&std::fs::read(path)?)?;
            let v: Vec<f32> = serde_json::from_value(obj["weights"].clone())?;
            if obj["schema"] != 2 || v.iter().any(|x| x.abs() >= 100.) {
                return Err("invalid network".into());
            }
            v.try_into().map_err(|_| "shape".into())
        })
        .transpose()?;
    let ratio = a as f64 / b as f64;
    let modern = args.iter().any(|x| x == "--improved") || net.is_some();
    if let Some(path) = arg("--vision") {
        let obj: serde_json::Value = serde_json::from_slice(&std::fs::read(path)?)?;
        let raw: Vec<f32> = serde_json::from_value(obj["weights"].clone())?;
        let weights: [f32; 512] = raw.try_into().map_err(|_| "shape")?;
        if obj["schema"] != 3 {
            return Err("invalid schema".into());
        }
        let detector = if args.iter().any(|k| k == "--protect") {
            Some(
                faces::Cascade::load(&std::fs::read(
                    std::path::Path::new(path).with_file_name("face.bin"),
                )?)
                .ok_or("face model")?,
            )
        } else {
            None
        };
        let start = std::time::Instant::now();
        let v = scene
            .vision(&img, ratio, &subjects, &weights, detector.as_ref())
            .ok_or("invalid weights")?;
        let elapsed = start.elapsed().as_micros();
        let mut out =
            json!({"engine":"vision-v2","faces":v.faces,"gain":v.confidence,"compute_us":elapsed});
        if args.iter().any(|k| k == "--candidates") {
            out["candidates"] = json!(v
                .candidates
                .iter()
                .zip(&v.features)
                .map(|(p, x)| json!({"rect":p.rect,"score":p.score,"x":x}))
                .collect::<Vec<_>>());
        }
        let (status, ps) = scene.choose_vision(v);
        out["status"] = json!(status);
        out["proposals"] = json!(ps
            .iter()
            .map(|p| json!({"rect":p.rect,"score":p.score}))
            .collect::<Vec<_>>());
        std::fs::write(arg("--json").ok_or("json")?, out.to_string())?;
        return Ok(());
    }
    let (status, ps) = if modern {
        scene.recommend(ratio, &subjects, net.as_ref())
    } else {
        scene.propose(ratio, &subjects, model)
    };
    let candidates = if args.iter().any(|x| x == "--candidates") {
        scene
            .candidates(ratio, &subjects, net.as_ref())
            .iter()
            .map(|p| json!({"rect":p.rect,"x":scene.context(p,&subjects),"score":p.score}))
            .collect::<Vec<_>>()
    } else {
        vec![]
    };
    let features = arg("--features")
        .map(parse)
        .transpose()?
        .and_then(|r| scene.features(r, &subjects));
    let result = json!({"candidates":candidates,"status":status,"engine":if net.is_some(){"rank8"}else if modern{"context"}else if model.is_some(){"linear"}else{"heuristic"},"features":features,"proposals":ps.iter().map(|p|json!({"rect":p.rect,"score":p.score,"features":p.features})).collect::<Vec<_>>()});
    std::fs::write(arg("--json").ok_or("json")?, result.to_string())?;
    Ok(())
}
