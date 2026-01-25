package com.example.gymify;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AI Service Class: Handles API communication based on the official competition configuration.
 */
public class AIFeedbackService {

    // --- Official Competition Configuration ---
    private static final String API_URL = "https://gemma-3-27b-3ca9s.paas.ai.telus.com/v1/completions";
    private static final String API_KEY = "dc8704d41888afb2b889a8ebac81d12f";
    private static final String MODEL_NAME = "google/gemma-3-27b-it";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface FeedbackCallback {
        void onSuccess(String feedback);
        void onFailure(String error);
    }

    /**
     * Sends the prompt to the AI and executes the callback on the main thread.
     */
    public static void postPrompt(String fullPrompt, FeedbackCallback callback) {
        executor.execute(() -> {
            try {
                String response = makeHttpRequest(fullPrompt);
                String cleanFeedback = parseResponse(response);
                mainHandler.post(() -> callback.onSuccess(cleanFeedback));
            } catch (Exception e) {
                Log.e("GymAI_Network", "API Request Failed", e);
                mainHandler.post(() -> callback.onFailure(e.getMessage()));
            }
        });
    }

    private static String makeHttpRequest(String prompt) throws Exception {
        URL url = new URL(API_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Authorization", "Bearer " + API_KEY);
        conn.setDoOutput(true);

        // Build the official OpenAI-compatible JSON payload
        JSONObject jsonBody = new JSONObject();
        jsonBody.put("model", MODEL_NAME);
        jsonBody.put("prompt", prompt);
        jsonBody.put("max_tokens", 300);

        try (OutputStream os = conn.getOutputStream()) {
            byte[] input = jsonBody.toString().getBytes(StandardCharsets.UTF_8);
            os.write(input, 0, input.length);
        }

        int code = conn.getResponseCode();
        BufferedReader br;
        if (code >= 200 && code < 300) {
            br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
        } else {
            br = new BufferedReader(new InputStreamReader(conn.getErrorStream(), StandardCharsets.UTF_8));
        }

        StringBuilder response = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            response.append(line.trim());
        }
        
        if (code != 200) {
            throw new RuntimeException("HTTP " + code + ": " + response.toString());
        }
        return response.toString();
    }

    private static String parseResponse(String jsonResponse) {
        try {
            // Parse OpenAI completions format: choices[0].text
            JSONObject jsonObject = new JSONObject(jsonResponse);
            return jsonObject.getJSONArray("choices")
                    .getJSONObject(0)
                    .getString("text")
                    .trim();
        } catch (Exception e) {
            return "Parsing error: " + jsonResponse;
        }
    }
}
