/*
 * Copyright 2011 Azwan Adli Abdullah
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.gh4a;

import android.app.Activity;
import android.app.Application;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.content.res.Configuration;
import android.os.Build;
import android.util.LongSparseArray;

import com.gh4a.fragment.SettingsFragment;
import com.gh4a.utils.StringUtils;
import com.gh4a.worker.NotificationsWorker;
import com.google.android.material.color.DynamicColors;
import com.meisolsson.githubsdk.model.User;
import com.tspoon.traceur.Traceur;

import org.json.JSONObject;
import org.ocpsoft.prettytime.PrettyTime;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * The Class Gh4Application.
 */
public class Gh4Application extends Application implements
        androidx.work.Configuration.Provider,
        OnSharedPreferenceChangeListener {
    public static final String LOG_TAG = "Gh4a";

    private static Gh4Application sInstance;
    private PrettyTime mPt;

    private static final int THEME_DARK = 0;
    private static final int THEME_LIGHT = 1;
    private static final int THEME_SYSTEM = 2;

    private static final String KEY_VERSION = "version";
    private static final String KEY_ACTIVE_LOGIN = "active_login";
    private static final String KEY_ALL_LOGINS = "logins";
    private static final String KEY_PREFIX_TOKEN = "token_";
    private static final String KEY_PREFIX_REFRESH_TOKEN = "refresh_token_";
    private static final String KEY_PREFIX_TOKEN_EXPIRES_AT = "token_expires_at_";
    private static final String KEY_PREFIX_USER_ID = "user_id_";
    private static final String KEY_OAUTH_CLIENT_ID = "oauth_client_id";
    private static final String KEY_OAUTH_CLIENT_SECRET = "oauth_client_secret";
    private static final String OAUTH_TOKEN_URL = "https://github.com/login/oauth/access_token";
    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final long TOKEN_REFRESH_SKEW_MS = 5 * 60 * 1000L;
    private static final Object sTokenRefreshLock = new Object();

    /*
     * (non-Javadoc)
     * @see android.app.Application#onCreate()
     */
    @Override
    public void onCreate() {
        super.onCreate();

        sInstance = this;

        SharedPreferences prefs = getPrefs();

        int prefsVersion = prefs.getInt(KEY_VERSION, 0);
        if (prefsVersion < 4) {
            SharedPreferences.Editor editor = prefs.edit()
                    .putInt(KEY_VERSION, 4);

            if (prefsVersion < 2) {
                // convert old-style login/token pref to new-style login list
                String login = prefs.getString("USER_LOGIN", null);
                String token = prefs.getString("Token", null);
                HashSet<String> loginSet = new HashSet<>();
                if (login != null && token != null) {
                    loginSet.add(login);
                }
                editor.putString(KEY_ACTIVE_LOGIN, login)
                        .putStringSet(KEY_ALL_LOGINS, loginSet)
                        .remove("USER_LOGIN")
                        .remove("Token");
                if (login != null && token != null) {
                    editor.putString(KEY_PREFIX_TOKEN + login, token);
                }
            }
            if (prefsVersion < 3 && prefs.contains(KEY_ALL_LOGINS)) {
                // Convert user IDs stored with old bindings (int) to format of new
                // bindings (long) ... unfortunately we didn't update the version when
                // doing that change :-/
                for (String login : prefs.getStringSet(KEY_ALL_LOGINS, null)) {
                    try {
                        final String key = KEY_PREFIX_USER_ID + login;
                        int userId = prefs.getInt(key, -1);
                        editor.putLong(key, userId);
                    } catch (ClassCastException e) {
                        // already using the new format, ignore
                    }
                }
            }
            if (prefsVersion < 4) {
                // Convert old 'LightDark' theme to light one
                if (prefs.getInt(SettingsFragment.KEY_THEME, THEME_LIGHT) == 2) {
                    editor.putInt(SettingsFragment.KEY_THEME, THEME_LIGHT);
                }
            }
            editor.apply();
        }

        prefs.registerOnSharedPreferenceChangeListener(this);
        updateTheme(prefs);
        if (BuildConfig.DEBUG) {
            Traceur.enableLogging();
        }

        mPt = new PrettyTime();
        ServiceFactory.initClient(this);

        updateNotificationWorker(prefs);
    }

    private void updateNotificationWorker(SharedPreferences prefs) {
        if (isAuthorized() && prefs.getBoolean(SettingsFragment.KEY_NOTIFICATIONS, false)) {
            int intervalMinutes = prefs.getInt(SettingsFragment.KEY_NOTIFICATION_INTERVAL, 15);
            NotificationsWorker.schedule(this, intervalMinutes);
        } else {
            NotificationsWorker.cancel(this);
        }
    }

    private void updateTheme(SharedPreferences prefs) {
        int theme = prefs.getInt(SettingsFragment.KEY_THEME,
                getResources().getInteger(R.integer.default_theme));
        final int nightMode;

        switch (theme) {
            case THEME_DARK: nightMode = AppCompatDelegate.MODE_NIGHT_YES; break;
            case THEME_SYSTEM: nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM; break;
            default: nightMode = AppCompatDelegate.MODE_NIGHT_NO; break;
        }
        AppCompatDelegate.setDefaultNightMode(nightMode);
    }

    public static void applyThemeOverlays(@NonNull Activity activity) {
        Gh4Application app = get();
        if (app == null) {
            return;
        }
        SharedPreferences prefs = app.getPrefs();
        if (DynamicColors.isDynamicColorAvailable()
                && prefs.getBoolean(SettingsFragment.KEY_DYNAMIC_COLORS, true)) {
            DynamicColors.applyToActivityIfAvailable(activity);
        }
        boolean isDark = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (isDark && prefs.getBoolean(SettingsFragment.KEY_AMOLED_DARK, false)) {
            activity.getTheme().applyStyle(R.style.ThemeOverlay_App_AmoledDark, true);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            mPt = new PrettyTime(newConfig.getLocales().get(0));
        } else {
            mPt = new PrettyTime(newConfig.locale);
        }
    }

    public PrettyTime getPrettyTimeInstance() {
        return mPt;
    }

    public void setActiveLogin(String login) {
        if (getPrefs().getStringSet(KEY_ALL_LOGINS, null).contains(login)) {
            getPrefs().edit()
                    .putString(KEY_ACTIVE_LOGIN, login)
                    .apply();
        }
    }

    public String getAuthLogin() {
        return getPrefs().getString(KEY_ACTIVE_LOGIN, null);
    }

    public LongSparseArray<String> getAccounts() {
        LongSparseArray<String> accounts = new LongSparseArray<>();
        for (String login : getPrefs().getStringSet(KEY_ALL_LOGINS, null)) {
            long id = getPrefs().getLong(KEY_PREFIX_USER_ID + login, -1);
            if (id > 0) {
                accounts.put(id, login);
            }
        }
        return accounts;
    }

    public String getAuthToken() {
        String login = getAuthLogin();
        return login != null ? getPrefs().getString(KEY_PREFIX_TOKEN + login, null) : null;
    }

    public String getRefreshToken() {
        String login = getAuthLogin();
        return login != null ? getPrefs().getString(KEY_PREFIX_REFRESH_TOKEN + login, null) : null;
    }

    public String getValidAuthToken() {
        String login = getAuthLogin();
        if (login == null) {
            return null;
        }
        SharedPreferences prefs = getPrefs();
        String token = prefs.getString(KEY_PREFIX_TOKEN + login, null);
        long expiresAt = prefs.getLong(KEY_PREFIX_TOKEN_EXPIRES_AT + login, 0L);
        if (token != null && expiresAt > 0L
                && System.currentTimeMillis() + TOKEN_REFRESH_SKEW_MS >= expiresAt) {
            String refreshed = refreshAuthToken(token);
            if (refreshed != null) {
                return refreshed;
            }
        }
        return token;
    }

    /**
     * Exchanges the stored OAuth refresh_token for a new access_token when the token expires
     * or returns HTTP 401. Safe to call concurrently from OkHttp interceptors/authenticators.
     */
    public String refreshAuthToken(String failedToken) {
        synchronized (sTokenRefreshLock) {
            String login = getAuthLogin();
            if (login == null || !hasOauthCredentials()) {
                return null;
            }
            SharedPreferences prefs = getPrefs();
            String currentToken = prefs.getString(KEY_PREFIX_TOKEN + login, null);
            // Another thread already refreshed the token while we waited for the lock.
            if (currentToken != null && failedToken != null && !currentToken.equals(failedToken)) {
                return currentToken;
            }
            String refreshToken = prefs.getString(KEY_PREFIX_REFRESH_TOKEN + login, null);
            if (StringUtils.isBlank(refreshToken)) {
                return null;
            }
            try {
                JSONObject body = new JSONObject();
                body.put("client_id", getOauthClientId());
                body.put("client_secret", getOauthClientSecret());
                body.put("grant_type", "refresh_token");
                body.put("refresh_token", refreshToken);

                Request request = new Request.Builder()
                        .url(OAUTH_TOKEN_URL)
                        .header("Accept", "application/json")
                        .post(RequestBody.create(body.toString(), JSON_MEDIA_TYPE))
                        .build();

                OkHttpClient client = ServiceFactory.getHttpClientBuilder()
                        .authenticator(okhttp3.Authenticator.NONE)
                        .build();
                try (Response response = client.newCall(request).execute()) {
                    ResponseBody respBody = response.body();
                    if (!response.isSuccessful() || respBody == null) {
                        return null;
                    }
                    JSONObject json = new JSONObject(respBody.string());
                    String newAccessToken = json.optString("access_token", "");
                    if (StringUtils.isBlank(newAccessToken)) {
                        return null;
                    }
                    String newRefreshToken = json.optString("refresh_token", refreshToken);
                    long expiresIn = json.optLong("expires_in", 0L);
                    long expiresAt = expiresIn > 0L
                            ? System.currentTimeMillis() + expiresIn * 1000L : 0L;

                    prefs.edit()
                            .putString(KEY_PREFIX_TOKEN + login, newAccessToken)
                            .putString(KEY_PREFIX_REFRESH_TOKEN + login, newRefreshToken)
                            .putLong(KEY_PREFIX_TOKEN_EXPIRES_AT + login, expiresAt)
                            .apply();
                    return newAccessToken;
                }
            } catch (IOException | org.json.JSONException e) {
                return null;
            }
        }
    }

    public boolean isBuildOauthConfigured() {
        return isValidOauthPair(BuildConfig.CLIENT_ID, BuildConfig.CLIENT_SECRET);
    }

    public boolean hasCustomOauthCredentials() {
        SharedPreferences prefs = getPrefs();
        return isValidOauthPair(
                prefs.getString(KEY_OAUTH_CLIENT_ID, null),
                prefs.getString(KEY_OAUTH_CLIENT_SECRET, null));
    }

    public boolean hasOauthCredentials() {
        return hasCustomOauthCredentials() || isBuildOauthConfigured();
    }

    public String getOauthClientId() {
        if (hasCustomOauthCredentials()) {
            return getPrefs().getString(KEY_OAUTH_CLIENT_ID, null);
        }
        return isBuildOauthConfigured() ? BuildConfig.CLIENT_ID : null;
    }

    public String getOauthClientSecret() {
        if (hasCustomOauthCredentials()) {
            return getPrefs().getString(KEY_OAUTH_CLIENT_SECRET, null);
        }
        return isBuildOauthConfigured() ? BuildConfig.CLIENT_SECRET : null;
    }

    public void setOauthCredentials(String clientId, String clientSecret) {
        SharedPreferences.Editor editor = getPrefs().edit();
        if (StringUtils.isBlank(clientId) || StringUtils.isBlank(clientSecret)) {
            editor.remove(KEY_OAUTH_CLIENT_ID).remove(KEY_OAUTH_CLIENT_SECRET);
        } else {
            editor.putString(KEY_OAUTH_CLIENT_ID, clientId.trim())
                    .putString(KEY_OAUTH_CLIENT_SECRET, clientSecret.trim());
        }
        editor.apply();
    }

    private static boolean isValidOauthPair(String clientId, String clientSecret) {
        return !StringUtils.isBlank(clientId)
                && !clientId.startsWith("dummy")
                && !StringUtils.isBlank(clientSecret)
                && !clientSecret.startsWith("dummy");
    }

    public void addAccount(User user, String token) {
        addAccount(user, token, null, 0L);
    }

    public void addAccount(User user, String token, String refreshToken, long expiresInSeconds) {
        SharedPreferences prefs = getPrefs();
        String login = user.login();
        final Set<String> logins = StringUtils.getEditableStringSetFromPrefs(prefs, KEY_ALL_LOGINS);
        logins.add(login);

        SharedPreferences.Editor editor = prefs.edit()
                .putString(KEY_ACTIVE_LOGIN, login)
                .putStringSet(KEY_ALL_LOGINS, logins)
                .putString(KEY_PREFIX_TOKEN + login, token)
                .putLong(KEY_PREFIX_USER_ID + login, user.id());
        if (!StringUtils.isBlank(refreshToken)) {
            editor.putString(KEY_PREFIX_REFRESH_TOKEN + login, refreshToken);
        } else {
            editor.remove(KEY_PREFIX_REFRESH_TOKEN + login);
        }
        if (expiresInSeconds > 0L) {
            editor.putLong(KEY_PREFIX_TOKEN_EXPIRES_AT + login,
                    System.currentTimeMillis() + expiresInSeconds * 1000L);
        } else {
            editor.remove(KEY_PREFIX_TOKEN_EXPIRES_AT + login);
        }
        editor.apply();

        updateNotificationWorker(prefs);
    }

    public User getCurrentAccountInfoForAvatar() {
        String login = getAuthLogin();
        if (login != null) {
            long userId = getPrefs().getLong(KEY_PREFIX_USER_ID + login, -1);
            if (userId >= 0) {
                return User.builder().login(login).id(userId).build();
            }
        }
        return null;
    }

    public void setCurrentAccountInfo(User user) {
        getPrefs().edit()
                .putLong(KEY_PREFIX_USER_ID + user.login(), user.id())
                .apply();
    }

    public void logout() {
        String login = getAuthLogin();
        if (login == null) {
            return;
        }

        Set<String> logins = StringUtils.getEditableStringSetFromPrefs(getPrefs(), KEY_ALL_LOGINS);
        logins.remove(login);

        getPrefs().edit()
                .putString(KEY_ACTIVE_LOGIN, logins.size() > 0 ? logins.iterator().next() : null)
                .putStringSet(KEY_ALL_LOGINS, logins)
                .remove(KEY_PREFIX_TOKEN + login)
                .remove(KEY_PREFIX_REFRESH_TOKEN + login)
                .remove(KEY_PREFIX_TOKEN_EXPIRES_AT + login)
                .remove(KEY_PREFIX_USER_ID + login)
                .apply();

        NotificationsWorker.cancel(this);
    }

    private SharedPreferences getPrefs() {
        return getSharedPreferences(SettingsFragment.PREF_NAME, MODE_PRIVATE);
    }

    public static Gh4Application get() {
        return sInstance;
    }

    public boolean isAuthorized() {
        return getAuthLogin() != null && getAuthToken() != null;
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (key.equals(SettingsFragment.KEY_THEME)) {
            updateTheme(sharedPreferences);
        }
    }

    @NonNull
    @Override
    public androidx.work.Configuration getWorkManagerConfiguration() {
        return new androidx.work.Configuration.Builder().build();
    }
}
