package com.gh4a.utils;

import com.gh4a.Gh4Application;
import com.gh4a.ServiceFactory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

import io.reactivex.Single;
import io.reactivex.schedulers.Schedulers;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class GraphQlClient {
    private static final String GRAPHQL_URL = "https://api.github.com/graphql";
    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");

    private GraphQlClient() {
    }

    public static Single<JSONObject> execute(String query, JSONObject variables) {
        return Single.fromCallable(() -> {
            JSONObject payload = new JSONObject();
            payload.put("query", query);
            if (variables != null) {
                payload.put("variables", variables);
            }

            OkHttpClient.Builder builder = ServiceFactory.getHttpClientBuilder();
            String token = Gh4Application.get().getAuthToken();
            Request.Builder requestBuilder = new Request.Builder()
                    .url(GRAPHQL_URL)
                    .post(RequestBody.create(payload.toString(), JSON_MEDIA_TYPE));
            if (token != null) {
                requestBuilder.header("Authorization", "Bearer " + token);
            }

            try (Response response = builder.build().newCall(requestBuilder.build()).execute()) {
                ResponseBody body = response.body();
                String text = body != null ? body.string() : "";
                if (!response.isSuccessful()) {
                    throw new IOException("GraphQL HTTP " + response.code() + ": " + text);
                }
                JSONObject json = new JSONObject(text);
                JSONArray errors = json.optJSONArray("errors");
                if (errors != null && errors.length() > 0 && json.isNull("data")) {
                    throw new IOException(errors.getJSONObject(0).optString("message", "GraphQL error"));
                }
                return json.getJSONObject("data");
            } catch (JSONException e) {
                throw new IOException("Invalid GraphQL response", e);
            }
        }).subscribeOn(Schedulers.io());
    }

    public static Single<JSONObject> getJson(String url) {
        return Single.fromCallable(() -> {
            OkHttpClient.Builder builder = ServiceFactory.getHttpClientBuilder();
            Request.Builder requestBuilder = new Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json");
            String token = Gh4Application.get().getAuthToken();
            if (token != null) {
                requestBuilder.header("Authorization", "Bearer " + token);
            }
            try (Response response = builder.build().newCall(requestBuilder.build()).execute()) {
                ResponseBody body = response.body();
                String text = body != null ? body.string() : "";
                if (!response.isSuccessful()) {
                    throw new IOException("HTTP " + response.code() + ": " + text);
                }
                return new JSONObject(text);
            } catch (JSONException e) {
                throw new IOException("Invalid JSON response", e);
            }
        }).subscribeOn(Schedulers.io());
    }
}
