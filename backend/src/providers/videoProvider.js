/**
 * Unified Video Provider Adapter Interface for ClipForge AI.
 * Supports Gemini API (gemini-omni-1.2-flash), Runway API, and fal.ai.
 */

export class GeminiOmniProvider {
  constructor(apiKey, model = "gemini-omni-1.2-flash") {
    this.apiKey = apiKey;
    this.model = model;
  }

  assertConfigured() {
    if (!this.apiKey) {
      throw new Error("GEMINI_API_KEY is not configured on the backend proxy.");
    }
  }

  async submitGeneration(payload) {
    this.assertConfigured();
    const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
      this.model
    )}:predictLongRunning?key=${encodeURIComponent(this.apiKey)}`;

    const instance = {
      prompt: payload.prompt,
      ...(payload.referenceImageBase64
        ? {
            image: {
              bytesBase64Encoded: payload.referenceImageBase64,
              mimeType: payload.referenceImageMimeType || "image/jpeg",
            },
          }
        : {}),
    };

    const response = await fetch(endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        instances: [instance],
        parameters: {
          aspectRatio: payload.aspectRatio,
          durationSeconds: payload.durationSeconds,
          generateAudio: Boolean(payload.nativeAudio),
        },
      }),
    });

    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new Error(
        data?.error?.message || `Gemini API failed with HTTP ${response.status}`
      );
    }

    const operationName = data.name;
    if (!operationName) {
      throw new Error("Gemini API did not return a long-running operation name.");
    }

    return {
      jobId: encodeJobToken("GEMINI_OMNI", operationName),
      status: "QUEUED",
      progressPercent: 10,
    };
  }

  async pollStatus(operationName) {
    this.assertConfigured();
    const endpoint = `https://generativelanguage.googleapis.com/v1beta/${operationName}?key=${encodeURIComponent(
      this.apiKey
    )}`;

    const response = await fetch(endpoint);
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new Error(
        data?.error?.message || `Gemini poll failed with HTTP ${response.status}`
      );
    }

    if (!data.done) {
      return {
        status: "RENDERING",
        progressPercent: data?.metadata?.progressPercent ?? 55,
      };
    }

    if (data.error) {
      return {
        status: "FAILED",
        progressPercent: 0,
        errorMessage: data.error.message || "Video generation failed.",
      };
    }

    const videoUri =
      data?.response?.generateVideoResponse?.generatedSamples?.[0]?.video?.uri ||
      data?.response?.generatedVideos?.[0]?.uri ||
      null;

    return {
      status: videoUri ? "COMPLETED" : "FAILED",
      progressPercent: videoUri ? 100 : 0,
      videoUrl: videoUri,
      errorMessage: videoUri ? null : "Completed without a downloadable video URI.",
    };
  }
}

export class RunwayProvider {
  constructor(apiKey, apiVersion = "2024-11-06") {
    this.apiKey = apiKey;
    this.apiVersion = apiVersion;
    this.baseUrl = "https://api.dev.runwayml.com/v1";
  }

  assertConfigured() {
    if (!this.apiKey) {
      throw new Error("RUNWAY_API_KEY is not configured on the backend proxy.");
    }
  }

  mapRatio(aspectRatio) {
    switch (aspectRatio) {
      case "9:16":
        return "720:1280";
      case "16:9":
        return "1280:720";
      default:
        return "960:960";
    }
  }

  async submitGeneration(payload) {
    this.assertConfigured();
    const isImageToVideo = Boolean(payload.referenceImageBase64);
    const path = isImageToVideo ? "/image_to_video" : "/text_to_video";

    const body = {
      model: isImageToVideo ? "gen4_turbo" : "veo3",
      promptText: payload.prompt,
      ratio: this.mapRatio(payload.aspectRatio),
      duration: payload.durationSeconds,
      ...(isImageToVideo
        ? {
            promptImage: `data:${
              payload.referenceImageMimeType || "image/jpeg"
            };base64,${payload.referenceImageBase64}`,
          }
        : {}),
    };

    const response = await fetch(`${this.baseUrl}${path}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${this.apiKey}`,
        "X-Runway-Version": this.apiVersion,
      },
      body: JSON.stringify(body),
    });

    const data = await response.json().catch(() => ({}));
    if (!response.ok || !data.id) {
      throw new Error(
        data?.error || `Runway API failed with HTTP ${response.status}`
      );
    }

    return {
      jobId: encodeJobToken("RUNWAY", data.id),
      status: "QUEUED",
      progressPercent: 10,
    };
  }

  async pollStatus(taskId) {
    this.assertConfigured();
    const response = await fetch(`${this.baseUrl}/tasks/${encodeURIComponent(taskId)}`, {
      headers: {
        Authorization: `Bearer ${this.apiKey}`,
        "X-Runway-Version": this.apiVersion,
      },
    });

    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new Error(
        data?.error || `Runway poll failed with HTTP ${response.status}`
      );
    }

    const state = (data.status || "").toUpperCase();
    if (state === "SUCCEEDED") {
      return {
        status: "COMPLETED",
        progressPercent: 100,
        videoUrl: data.output?.[0] || null,
      };
    }
    if (state === "FAILED" || state === "CANCELLED") {
      return {
        status: "FAILED",
        progressPercent: 0,
        errorMessage: data.failure || "Runway render failed.",
      };
    }

    return {
      status: state === "RUNNING" ? "RENDERING" : "QUEUED",
      progressPercent:
        typeof data.progress === "number"
          ? Math.round(data.progress * 100)
          : state === "RUNNING"
          ? 55
          : 15,
    };
  }
}

export class FalAiProvider {
  constructor(
    apiKey,
    textModel = process.env.FAL_MODEL_ID || "fal-ai/kling-video/v1.6/standard/text-to-video",
    imageModel = "fal-ai/kling-video/v1.6/standard/image-to-video"
  ) {
    this.apiKey = apiKey;
    this.textModel = textModel;
    this.imageModel = imageModel;
  }

  assertConfigured() {
    if (!this.apiKey) {
      throw new Error("FAL_KEY is not configured on the backend proxy.");
    }
  }

  async submitGeneration(payload) {
    this.assertConfigured();
    const hasImage = Boolean(payload.referenceImageBase64);
    const modelId = hasImage ? this.imageModel : this.textModel;
    const body = {
      prompt: payload.prompt,
      aspect_ratio: payload.aspectRatio,
      duration: String(payload.durationSeconds),
      ...(hasImage
        ? {
            image_url: `data:${
              payload.referenceImageMimeType || "image/jpeg"
            };base64,${payload.referenceImageBase64}`,
          }
        : {}),
    };

    const response = await fetch(`https://queue.fal.run/${modelId}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Key ${this.apiKey}`,
      },
      body: JSON.stringify(body),
    });

    const data = await response.json().catch(() => ({}));
    if (!response.ok || !data.request_id) {
      throw new Error(
        data?.detail || `fal.ai API failed with HTTP ${response.status}`
      );
    }

    return {
      jobId: encodeJobToken("FAL_AI", `${modelId}::${data.request_id}`),
      status: "QUEUED",
      progressPercent: 10,
    };
  }

  async pollStatus(compositeId) {
    this.assertConfigured();
    const [modelId, requestId] = compositeId.split("::");
    const statusRes = await fetch(
      `https://queue.fal.run/${modelId}/requests/${encodeURIComponent(requestId)}/status`,
      { headers: { Authorization: `Key ${this.apiKey}` } }
    );
    const statusData = await statusRes.json().catch(() => ({}));
    if (!statusRes.ok) {
      throw new Error(`fal.ai status failed with HTTP ${statusRes.status}`);
    }

    const queueStatus = (statusData.status || "").toUpperCase();
    if (queueStatus === "COMPLETED") {
      const resultRes = await fetch(
        `https://queue.fal.run/${modelId}/requests/${encodeURIComponent(requestId)}`,
        { headers: { Authorization: `Key ${this.apiKey}` } }
      );
      const resultData = await resultRes.json().catch(() => ({}));
      const videoUrl = resultData?.video?.url || null;
      return {
        status: videoUrl ? "COMPLETED" : "FAILED",
        progressPercent: videoUrl ? 100 : 0,
        videoUrl,
        errorMessage: videoUrl ? null : "fal.ai completed without video URL.",
      };
    }

    if (queueStatus === "FAILED") {
      return {
        status: "FAILED",
        progressPercent: 0,
        errorMessage: statusData?.error || "fal.ai render failed.",
      };
    }

    return {
      status: queueStatus === "IN_PROGRESS" ? "RENDERING" : "QUEUED",
      progressPercent: queueStatus === "IN_PROGRESS" ? 55 : 15,
    };
  }
}

export function encodeJobToken(provider, upstreamId) {
  return Buffer.from(JSON.stringify({ provider, upstreamId }), "utf8").toString(
    "base64url"
  );
}

export function decodeJobToken(token) {
  const raw = Buffer.from(token, "base64url").toString("utf8");
  return JSON.parse(raw);
}

export function createProvidersFromEnv() {
  return {
    GEMINI_OMNI: new GeminiOmniProvider(
      process.env.GEMINI_API_KEY,
      process.env.GEMINI_VIDEO_MODEL || "gemini-omni-1.2-flash"
    ),
    RUNWAY: new RunwayProvider(
      process.env.RUNWAY_API_KEY,
      process.env.RUNWAY_API_VERSION || "2024-11-06"
    ),
    FAL_AI: new FalAiProvider(process.env.FAL_KEY),
  };
}
