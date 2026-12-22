use super::*;
use reqwest::multipart::{Form, Part};
fn sample() -> Value {
    json!({"requestId":"r1","frameId":"f1","locale":"id","sourcePx":[160,120],"outputAspect":4./3.,"zoomRef":1,"zoomRange":[1,2],
 "qualityFlags":[],"allowedCandidates":[{"id":"c0","rect":[0,0,1,1]},{"id":"c1","rect":[0.2,0.3,0.5,0.5]}]})
}
#[test]
fn invalid_metadata() {
    for rect in [
        json!([0, 0, 0.2, 0.2]),
        json!([0, 0, 1, 0.6]),
        json!([0.7, 0, 0.5, 0.5]),
        json!([0, 0, 1, 1]),
    ] {
        let mut meta = sample();
        meta["allowedCandidates"][1]["rect"] = rect;
        assert!(
            serde_json::from_value::<Meta>(meta)
                .unwrap()
                .validate()
                .is_err()
        )
    }
}
#[test]
fn reject_model_errors() {
    let m: Meta = serde_json::from_value(sample()).unwrap();
    let mut plan = Plan {
        decision: "SELECT".into(),
        best_id: json!("c1"),
        alternate_id: json!("c0"),
        label: "Laut".into(),
    };
    assert!(m.accepts(&plan));
    plan.alternate_id = json!("c1");
    assert!(!m.accepts(&plan));
    plan.best_id = json!("unknown");
    assert!(!m.accepts(&plan));
    assert!(parse_provider(br#"{"status":"incomplete"}"#).is_err());
    assert!(parse_provider(b"{}").is_err());
    let text = serde_json::to_string(&plan).unwrap();
    assert!(parse_provider(json!({"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":text}]}]}).to_string().as_bytes()).is_ok());
}
#[test]
fn breaker() {
    let mut q = Quota::default();
    for _ in 0..3 {
        q.record(false);
    }
    assert!(q.until.is_some());
}
#[tokio::test]
async fn replay_http() {
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let root = format!("http://{}", listener.local_addr().unwrap());
    let state = Arc::new(App {
        provider: Provider::Replay,
        tokens: vec!["client".into()],
        expires: Instant::now() + Duration::from_secs(5),
        quota: Mutex::default(),
        cap: 1,
        timeout: Duration::from_secs(1),
        slots: tokio::sync::Semaphore::new(1),
    });
    let server = tokio::spawn(async move { axum::serve(listener, routes(state)).await.unwrap() });
    let http = reqwest::Client::new();
    assert_eq!(
        http.get(format!("{root}/health"))
            .send()
            .await
            .unwrap()
            .status(),
        204
    );
    let mut jpg = vec![];
    JpegEncoder::new(&mut jpg)
        .encode_image(&DynamicImage::new_rgb8(160, 120))
        .unwrap();
    let send = |token: &str, id: &str, bytes: Vec<u8>| {
        let mut data = sample();
        data["requestId"] = json!(id);
        let form = Form::new()
            .text("metadata", data.to_string())
            .part("image", Part::bytes(bytes).mime_str("image/jpeg").unwrap());
        http.post(format!("{root}/v1/shot-plans"))
            .bearer_auth(token)
            .multipart(form)
            .send()
    };
    assert_eq!(
        send("invalid", "r", jpg.clone()).await.unwrap().status(),
        401
    );
    assert_eq!(send("client", "r", vec![7]).await.unwrap().status(), 400);
    let response = send("client", "r", jpg.clone()).await.unwrap();
    assert_eq!(response.headers()["X-Bidik-Replay"], "1");
    let res: Value = response.json().await.unwrap();
    assert_eq!(res["decision"], "KEEP");
    assert_eq!(res["requestId"], "r");
    assert_eq!(
        send("client", "r", jpg.clone()).await.unwrap().status(),
        409
    );
    assert_eq!(send("client", "r2", jpg).await.unwrap().status(), 429);
    server.abort();
}
#[tokio::test]
async fn timeout_and_upstream_errors() {
    let m: Meta = serde_json::from_value(sample()).unwrap();
    let delayed = std::future::pending::<Result<Plan>>();
    assert_eq!(
        bounded(&m, Duration::from_millis(2), delayed).await.err(),
        Some(Code::GATEWAY_TIMEOUT)
    );
    assert_eq!(
        bounded(&m, Duration::from_secs(1), async { Err(UP) })
            .await
            .err(),
        Some(Code::BAD_GATEWAY)
    );
}
