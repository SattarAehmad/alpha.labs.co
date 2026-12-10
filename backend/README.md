# ClipForge AI Backend Proxy

Secure Node.js proxy so Gemini (`gemini-omni-1.2-flash`), Runway, and fal.ai API keys are never embedded in the Android APK.

## Setup

1. Copy `.env.example` to `.env` and add your server-side API key(s):
   - `GEMINI_API_KEY`
   - `RUNWAY_API_KEY`
   - `FAL_KEY`
2. Install & start:
   ```bash
   npm install
   npm start
   ```
3. Deploy to Cloud Run, Railway, Render, or any HTTPS endpoint, then paste the base URL into **Profile -> Video Engine Proxy** inside the ClipForge AI Android app.
