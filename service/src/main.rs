use axum::{
    Json, Router,
    extract::{DefaultBodyLimit, Multipart, State},
    http::{HeaderMap, StatusCode as Code},
    response::{IntoResponse, Response},
    routing::{get, post},
};
use base64::{Engine, engine::general_purpose::STANDARD};
use image::{DynamicImage, ImageReader, codecs::jpeg::JpegEncoder};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::{
    collections::{HashMap, HashSet},
    env,
    io::Cursor,
    sync::{Arc, Mutex},
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};
use tokio::time::timeout;
const BAD: Code = Code::BAD_REQUEST;
const UP: Code = Code::BAD_GATEWAY;
type Result<T> = std::result::Result<T, Code>;
#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Meta {
    request_id: String,
    frame_id: String,
    locale: String,
    source_px: [u32; 2],
    output_aspect: f64,
    zoom_ref: f64,
    zoom_range: [f64; 2],
    allowed_candidates: Vec<Crop>,
    quality_flags: Vec<String>,
}
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Crop {
    id: String,
    rect: [f64; 4],
}
#[derive(Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Plan {
    decision: String,
    best_id: Value,
    alternate_id: Value,
    label: String,
}
fn check(ok: bool) -> Result<()> {
    if ok { Ok(()) } else { Err(BAD) }
}
fn tag(s: &str) -> bool {
    (1..=64).contains(&s.len()) && s.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'-')
}
impl Meta {
    fn validate(&self) -> Result<()> {
        let [w, h] = self.source_px;
        let [lo, hi] = self.zoom_range;
        check(
            tag(&self.request_id)
                && tag(&self.frame_id)
                && tag(&self.locale)
                && (64..=1536).contains(&w)
                && (64..=1536).contains(&h)
                && (self.output_aspect - w as f64 / h as f64).abs() < 0.002
                && lo > 0.
                && lo <= self.zoom_ref
                && self.zoom_ref <= hi
                && hi <= 500.
                && self.quality_flags.iter().all(|f| f == "dark")
                && self.quality_flags.len() <= 1
                && (2..=10).contains(&self.allowed_candidates.len()),
        )?;
        let mut ids = HashSet::new();
        let mut rects = Vec::new();
        for c in &self.allowed_candidates {
            let [x, y, a, b] = c.rect;
            check(
                c.id.starts_with('c')
                    && tag(&c.id)
                    && ids.insert(&c.id)
                    && x >= 0.
                    && y >= 0.
                    && x + a <= 1.000001
                    && y + b <= 1.000001
                    && a >= 0.05
                    && b >= 0.05
                    && (a - b).abs() < 0.002
                    && a.min(b) * hi >= self.zoom_ref * 0.9999
                    && !rects.contains(&c.rect),
            )?;
            rects.push(c.rect);
        }
        check(rects.contains(&[0., 0., 1., 1.]))
    }
    fn accepts(&self, p: &Plan) -> bool {
        let valid = |v: &Value| self.allowed_candidates.iter().any(|c| v == &c.id);
        !p.label.trim().is_empty()&&p.label.encode_utf16().count()<=48
 &&!p.label.chars().any(|c|c.is_control()||matches!(c,'<'|'>'|'\u{200b}'..='\u{200f}'|'\u{202a}'..='\u{202e}'|'\u{2060}'..='\u{206f}'))
 && match p.decision.as_str(){
 "SELECT"=>valid(&p.best_id)&&(p.alternate_id.is_null()||valid(&p.alternate_id)&&p.alternate_id!=p.best_id),
 "KEEP"|"NONE"=>p.best_id.is_null()&&p.alternate_id.is_null(),
 _=>false}
    }
}
fn render(m: &Meta, jpg: &[u8]) -> Result<Vec<Value>> {
    let [w, h] = m.source_px;
    let mut reader = ImageReader::with_format(Cursor::new(jpg), image::ImageFormat::Jpeg);
    let mut limits = image::Limits::default();
    limits.max_image_width = Some(w);
    limits.max_image_height = Some(h);
    limits.max_alloc = Some(32_000_000);
    reader.limits(limits);
    let img = reader.decode().map_err(|_| BAD)?;
    check(img.width() == w && img.height() == h)?;
    let mut parts = vec![
        json!({"type":"input_text","text":format!("Locale {}. Aspect {:.4}. Flags {:?}.",m.locale,m.output_aspect,m.quality_flags)}),
    ];
    for c in &m.allowed_candidates {
        let [x, y, a, b] = c.rect;
        let left = (x * w as f64).round() as u32;
        let top = (y * h as f64).round() as u32;
        let pw = (((x + a) * w as f64).round() as u32).min(w) - left;
        let ph = (((y + b) * h as f64).round() as u32).min(h) - top;
        let crop: DynamicImage = img.crop_imm(left, top, pw, ph);
        let view = crop.resize(512, 512, image::imageops::FilterType::Triangle);
        let mut bytes = vec![];
        JpegEncoder::new_with_quality(&mut bytes, 88)
            .encode_image(&view)
            .map_err(|_| BAD)?;
        parts.push(json!({"type":"input_text","text":format!("{} {} {:.2}x",c.id,if a==1.{"original"}else{"candidate"},1./a)}));
        parts.push(json!({"type":"input_image","image_url":format!("data:image/jpeg;base64,{}",STANDARD.encode(bytes)),"detail":"high"}));
    }
    Ok(parts)
}
enum Provider {
    OpenAi(reqwest::Client, String),
    #[cfg(debug_assertions)]
    Replay,
}
impl Provider {
    async fn call(&self, parts: Vec<Value>) -> Result<Plan> {
        match self {
            #[cfg(debug_assertions)]
            Self::Replay => Ok(Plan {
                decision: "KEEP".into(),
                best_id: Value::Null,
                alternate_id: Value::Null,
                label: "DEBUG REPLAY".into(),
            }),
            Self::OpenAi(client, key) => {
                let body = json!({"model":"gpt-5.4-mini-2026-03-17","store":false,"max_output_tokens":256,
 "instructions":include_str!("../prompt-v1.txt"),"input":[{"role":"user","content":parts}],
 "text":{"format":{"type":"json_schema","name":"bidik_choice","strict":true,"schema":{"type":"object","additionalProperties":false,
 "required":["decision","bestId","alternateId","label"],"properties":{"decision":{"type":"string","enum":["SELECT","KEEP","NONE"]},"bestId":{"type":["string","null"]},"alternateId":{"type":["string","null"]},"label":{"type":"string","maxLength":48}}}}}});
                let mut res = client
                    .post("https://api.openai.com/v1/responses")
                    .bearer_auth(key)
                    .json(&body)
                    .send()
                    .await
                    .map_err(|_| UP)?;
                if !res.status().is_success() {
                    return Err(if res.status() == Code::TOO_MANY_REQUESTS {
                        Code::TOO_MANY_REQUESTS
                    } else {
                        UP
                    });
                }
                let mut buf = Vec::new();
                while let Some(chunk) = res.chunk().await.map_err(|_| UP)? {
                    if buf.len() + chunk.len() > 65536 {
                        return Err(UP);
                    }
                    buf.extend_from_slice(&chunk);
                }
                parse_provider(&buf)
            }
        }
    }
}
fn parse_provider(buf: &[u8]) -> Result<Plan> {
    let raw: Value = serde_json::from_slice(buf).map_err(|_| UP)?;
    if raw["status"] != "completed" {
        return Err(UP);
    }
    let mut messages = raw["output"]
        .as_array()
        .ok_or(UP)?
        .iter()
        .filter(|v| v["type"] == "message");
    let content = messages.next().ok_or(UP)?["content"].as_array().ok_or(UP)?;
    if messages.next().is_some() || content.len() != 1 || content[0]["type"] != "output_text" {
        return Err(UP);
    }
    serde_json::from_str(content[0]["text"].as_str().ok_or(UP)?).map_err(|_| UP)
}

#[derive(Default)]
struct Quota {
    day: u64,
    ids: HashSet<String>,
    by_install: HashMap<usize, usize>,
    failures: u32,
    until: Option<Instant>,
}
impl Quota {
    fn reserve(&mut self, id: String, install: usize, cap: usize) -> Result<()> {
        let today = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs()
            / 86400;
        if today != self.day {
            *self = Self {
                day: today,
                ..Default::default()
            }
        }
        if self.until.is_some_and(|t| Instant::now() < t) {
            return Err(Code::SERVICE_UNAVAILABLE);
        }
        if self.ids.contains(&id) {
            return Err(Code::CONFLICT);
        }
        let used = self.by_install.entry(install).or_default();
        if self.ids.len() >= cap || *used >= 20 {
            return Err(Code::TOO_MANY_REQUESTS);
        }
        self.ids.insert(id);
        *used += 1;
        Ok(())
    }
    fn record(&mut self, success: bool) {
        self.failures = if success { 0 } else { self.failures + 1 };
        if self.failures >= 3 {
            self.until = Some(Instant::now() + Duration::from_secs(60));
            self.failures = 0;
        }
    }
}
struct App {
    provider: Provider,
    tokens: Vec<String>,
    expires: Instant,
    quota: Mutex<Quota>,
    cap: usize,
    timeout: Duration,
    slots: tokio::sync::Semaphore,
}
async fn bounded(
    m: &Meta,
    limit: Duration,
    call: impl Future<Output = Result<Plan>>,
) -> Result<Plan> {
    let p = timeout(limit, call)
        .await
        .map_err(|_| Code::GATEWAY_TIMEOUT)??;
    if !m.accepts(&p) {
        return Err(UP);
    }
    Ok(p)
}
async fn plan(
    State(app): State<Arc<App>>,
    headers: HeaderMap,
    mut form: Multipart,
) -> Result<Response> {
    let token = headers
        .get("authorization")
        .and_then(|s| s.to_str().ok())
        .and_then(|s| s.strip_prefix("Bearer "))
        .ok_or(Code::UNAUTHORIZED)?;
    let install = app
        .tokens
        .iter()
        .position(|v| v == token)
        .filter(|_| Instant::now() < app.expires)
        .ok_or(Code::UNAUTHORIZED)?;
    let _slot = app
        .slots
        .try_acquire()
        .map_err(|_| Code::TOO_MANY_REQUESTS)?;
    let (mut bytes, mut metadata) = (None, None);
    while let Some(field) = form.next_field().await.map_err(|_| BAD)? {
        match field.name() {
            Some("metadata") if metadata.is_none() => {
                let data = field.bytes().await.map_err(|_| BAD)?;
                check(data.len() <= 16384)?;
                metadata = Some(serde_json::from_slice::<Meta>(&data).map_err(|_| BAD)?);
            }
            Some("image") if bytes.is_none() => {
                check(field.content_type() == Some("image/jpeg"))?;
                bytes = Some(field.bytes().await.map_err(|_| BAD)?);
            }
            _ => return Err(BAD),
        }
    }
    let m = metadata.ok_or(BAD)?;
    m.validate()?;
    let bytes = bytes.ok_or(BAD)?;
    check(bytes.len() <= 2_000_000)?;
    let (m, parts) = tokio::task::spawn_blocking(move || render(&m, &bytes).map(|p| (m, p)))
        .await
        .map_err(|_| UP)??;
    app.quota
        .lock()
        .unwrap()
        .reserve(m.request_id.clone(), install, app.cap)?;
    let result = bounded(&m, app.timeout, app.provider.call(parts)).await;
    app.quota.lock().unwrap().record(result.is_ok());
    let p = result?;
    let reply=Json(json!({"schemaVersion":1,"requestId":m.request_id,"frameId":m.frame_id,"decision":p.decision,"bestId":p.best_id,"alternateId":p.alternate_id,"label":p.label})).into_response();
    #[cfg(debug_assertions)]
    if matches!(app.provider, Provider::Replay) {
        return Ok(([("X-Bidik-Replay", "1")], reply).into_response());
    }
    Ok(reply)
}
fn routes(app: Arc<App>) -> Router {
    Router::new()
        .route("/health", get(|| async { Code::NO_CONTENT }))
        .route("/v1/shot-plans", post(plan))
        .layer(DefaultBodyLimit::max(2_025_000))
        .with_state(app)
}
#[tokio::main]
async fn main() {
    let provider = match env::var("BIDIK_PROVIDER").as_deref() {
        #[cfg(debug_assertions)]
        Ok("replay") => Provider::Replay,
        Ok("openai") => {
            let key = env::var("OPENAI_API_KEY").expect("missing server key");
            assert!(!key.trim().is_empty());
            Provider::OpenAi(
                reqwest::Client::builder()
                    .redirect(reqwest::redirect::Policy::none())
                    .retry(reqwest::retry::never())
                    .build()
                    .unwrap(),
                key,
            )
        }
        _ => panic!("set BIDIK_PROVIDER"),
    };
    let tokens: Vec<_> = env::var("BIDIK_SESSIONS")
        .expect("missing sessions")
        .split(',')
        .map(String::from)
        .collect();
    assert!(
        tokens
            .iter()
            .all(|t| t.len() == 32 && t.bytes().all(|b| b.is_ascii_hexdigit()))
    );
    let cap: usize = env::var("BIDIK_MAX_CALLS")
        .unwrap_or_default()
        .parse()
        .unwrap_or(0);
    assert!(cap <= 1000);
    let seconds: u64 = env::var("BIDIK_TIMEOUT")
        .unwrap_or_default()
        .parse()
        .unwrap_or(6);
    let app = Arc::new(App {
        provider,
        tokens,
        expires: Instant::now() + Duration::from_secs(900),
        quota: Mutex::default(),
        cap,
        timeout: Duration::from_secs(seconds.clamp(1, 10)),
        slots: tokio::sync::Semaphore::new(2),
    });
    let bind = env::var("BIDIK_BIND").unwrap_or_else(|_| "127.0.0.1:8080".into());
    axum::serve(
        tokio::net::TcpListener::bind(bind).await.unwrap(),
        routes(app),
    )
    .await
    .unwrap();
}
#[cfg(all(test, debug_assertions))]
mod tests;
