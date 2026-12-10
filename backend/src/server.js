import "dotenv/config";
import express from "express";
import cors from "cors";
import admin from "firebase-admin";
import {
  createProvidersFromEnv,
  decodeJobToken,
} from "./providers/videoProvider.js";

const app = express();
app.use(cors());
app.use(express.json({ limit: "15mb" }));

if (!admin.apps.length) {
  admin.initializeApp({
    projectId: process.env.FIREBASE_PROJECT_ID || undefined,
  });
}

const providers = createProvidersFromEnv();

const requireFirebaseAuth = process.env.REQUIRE_FIREBASE_AUTH === "true";

async function verifyFirebaseAuth(req, res, next) {
  const authHeader = req.headers.authorization || "";
  if (!authHeader.startsWith("Bearer ")) {
    if (!requireFirebaseAuth) {
      req.user = null;
      return next();
    }
    return res.status(401).json({ error: "Missing Bearer Firebase ID token" });
  }
  try {
    const idToken = authHeader.slice(7).trim();
    const decoded = await admin.auth().verifyIdToken(idToken);
    req.user = decoded;
    return next();
  } catch (err) {
    return res.status(401).json({ error: "Invalid Firebase ID token" });
  }
}

app.get("/health", (_req, res) => {
  res.json({
    ok: true,
    providersConfigured: {
      GEMINI_OMNI: Boolean(process.env.GEMINI_API_KEY),
      RUNWAY: Boolean(process.env.RUNWAY_API_KEY),
      FAL_AI: Boolean(process.env.FAL_KEY),
    },
  });
});

app.post("/api/v1/videos/generate", verifyFirebaseAuth, async (req, res) => {
  try {
    const {
      provider = "GEMINI_OMNI",
      prompt,
      aspectRatio = "9:16",
      durationSeconds = 5,
      nativeAudio = true,
      stylePreset = "Cinematic",
      referenceImageBase64 = null,
      referenceImageMimeType = null,
    } = req.body || {};

    if (!prompt || typeof prompt !== "string" || prompt.trim().length === 0) {
      return res.status(400).json({ error: "Prompt is required" });
    }

    const adapter = providers[provider];
    if (!adapter) {
      return res.status(400).json({ error: `Unsupported provider: ${provider}` });
    }

    const fullPrompt = `${stylePreset} style. ${prompt.trim()}`;
    const result = await adapter.submitGeneration({
      prompt: fullPrompt,
      aspectRatio,
      durationSeconds,
      nativeAudio,
      referenceImageBase64,
      referenceImageMimeType,
    });

    return res.status(202).json({
      jobId: result.jobId,
      provider,
      status: result.status,
      progressPercent: result.progressPercent,
    });
  } catch (err) {
    return res.status(502).json({
      error: err?.message || "Upstream video generation failed",
    });
  }
});

app.get("/api/v1/videos/jobs/:jobId", verifyFirebaseAuth, async (req, res) => {
  try {
    const { provider, upstreamId } = decodeJobToken(req.params.jobId);
    const adapter = providers[provider];
    if (!adapter) {
      return res.status(400).json({ error: `Unknown provider in jobId` });
    }

    const statusResult = await adapter.pollStatus(upstreamId);
    return res.json({
      jobId: req.params.jobId,
      provider,
      status: statusResult.status,
      progressPercent: statusResult.progressPercent,
      videoUrl: statusResult.videoUrl || null,
      thumbnailUrl: statusResult.thumbnailUrl || null,
      errorMessage: statusResult.errorMessage || null,
    });
  } catch (err) {
    return res.status(502).json({
      error: err?.message || "Failed to poll render job",
    });
  }
});

const port = process.env.PORT || 8080;
app.listen(port, () => {
  console.log(`ClipForge AI proxy listening on port ${port}`);
});
