# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
Privacy-conscious daily readers who want news without tracking, profiling, ads or account lock-in. They skim headlines and read articles on their phone, at home or on the go. Secondary audiences named in the repo docs (not confirmed in the interview): commuters using text-to-speech, and power RSS users managing many custom feeds.

## Product Purpose
StreamFolio (`uk.sume.streamfolio`) is a native Android RSS/Atom news reader that removes noise, invasive ads, cloud tracking and algorithmic feeds. Success is a calm, fast reading experience that stays entirely on the device.

## Positioning
100% on-device: no telemetry, no tracking SDKs, no backend, no accounts. Summarization (Gemini Nano via ML Kit GenAI) and translation (ML Kit) run on the device, so article content is not sent to cloud AI services.

## Operating Context
Single-activity Jetpack Compose app with Material 3, distributed through Google Play. Features include curated multi-region feeds (14 regions), custom feeds and OPML, story grouping, reader mode, background TTS with lockscreen controls, bookmark collections, a home screen widget, offline caching and JSON backup/restore. Source of truth: `docs/00-project-overview.md`.

## Capabilities and Constraints
- Android 8.0+ (API 26+), Kotlin, Jetpack Compose, Material Design 3.
- On-device AI features depend on supported hardware and fall back gracefully.
- Documentation must be updated alongside any code change (see `CLAUDE.md`).

## Brand Commitments
The StreamFolio name, logo and launcher icon are binding and must be preserved. Nothing else visual was declared binding.

## Evidence on Hand
Existing brand and UI assets: `design_system/` (tokens, UI kit, brand assets), `landing/logo.png`, `app/src/main/res/`. No testimonials, user numbers or press are recorded; do not fabricate them.

## Product Principles
- Privacy is the product: never add UI that implies tracking, accounts or cloud processing.
- Reading comes first: content, not chrome, carries the screen.
- Native Material 3 behavior (system Back, edge-to-edge, Dynamic Color, dark theme) over bespoke patterns.
- Works offline and on modest hardware; AI features are optional enhancements.
