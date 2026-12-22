FROM rust:1.100.1-bookworm AS builder
WORKDIR /srv
COPY Cargo.lock Cargo.toml prompt-v1.txt ./
COPY src ./src
RUN cargo build --release --locked

FROM debian:bookworm-slim
COPY --from=builder /srv/target/release/bidik-service /usr/local/bin/
USER 65534:65534
ENV BIDIK_BIND=0.0.0.0:8080
EXPOSE 8080
ENTRYPOINT ["bidik-service"]
