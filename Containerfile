# The tools that make the app. They also work on a Raspberry Pi
FROM docker.io/library/debian:trixie-slim
RUN apt-get update && apt-get install -y --no-install-recommends openjdk-21-jdk-headless aapt zipalign apksigner curl unzip ca-certificates && rm -rf /var/lib/apt/lists/*
