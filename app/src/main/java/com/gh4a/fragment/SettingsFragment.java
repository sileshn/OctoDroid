package com.gh4a.fragment;

import android.Manifest;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.TwoStatePreference;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.gh4a.Gh4Application;
import com.gh4a.R;
import com.gh4a.activities.IssueListActivity;
import com.gh4a.activities.RepositoryActivity;
import com.gh4a.utils.OAuthBackupCrypto;
import com.gh4a.utils.RxUtils;
import com.gh4a.utils.StringUtils;
import com.gh4a.worker.NotificationsWorker;
import com.gh4a.widget.IntegerListPreference;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import io.reactivex.Completable;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.schedulers.Schedulers;

public class SettingsFragment extends PreferenceFragmentCompat implements
        Preference.OnPreferenceClickListener, Preference.OnPreferenceChangeListener {
    public interface OnStateChangeListener {
        void onThemeChanged();
    }

    public static final String PREF_NAME = "Gh4a-pref";

    public static final String KEY_THEME = "theme";
    public static final String KEY_DYNAMIC_COLORS = "dynamic_colors";
    public static final String KEY_AMOLED_DARK = "amoled_dark";
    public static final String KEY_START_PAGE = "start_page";
    public static final String KEY_TEXT_SIZE = "webview_initial_zoom";
    public static final String KEY_GIF_LOADING = "http_gif_load_mode";
    public static final String KEY_CUSTOM_TABS = "use_custom_tabs";
    public static final String KEY_NOTIFICATIONS = "notifications";
    public static final String KEY_NOTIFICATION_INTERVAL = "notification_interval";
    private static final String KEY_OAUTH_CREDENTIALS = "oauth_credentials";
    private static final String KEY_ABOUT = "about";
    private static final String KEY_OPEN_SOURCE_COMPONENTS = "open_source_components";
    public static final String REQUEST_KEY_OAUTH_CREDENTIALS = "oauth_credentials_updated";

    private OnStateChangeListener mListener;
    private IntegerListPreference mThemePref;
    private TwoStatePreference mDynamicColorsPref;
    private TwoStatePreference mAmoledDarkPref;
    private Preference mOauthCredentialsPref;
    private Preference mAboutPref;
    private Preference mOpenSourcePref;
    private TwoStatePreference mNotificationsPref;
    private IntegerListPreference mNotificationIntervalPref;

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        if (!(context instanceof OnStateChangeListener)) {
            throw new IllegalArgumentException("Activity must implement OnStateChangeListener");
        }
        mListener = (OnStateChangeListener) context;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        getPreferenceManager().setSharedPreferencesName(PREF_NAME);
        addPreferencesFromResource(R.xml.settings);

        mThemePref = findPreference(KEY_THEME);
        mThemePref.setOnPreferenceChangeListener(this);

        mDynamicColorsPref = findPreference(KEY_DYNAMIC_COLORS);
        if (DynamicColors.isDynamicColorAvailable()) {
            mDynamicColorsPref.setOnPreferenceChangeListener(this);
        } else {
            mDynamicColorsPref.setVisible(false);
        }

        mAmoledDarkPref = findPreference(KEY_AMOLED_DARK);
        mAmoledDarkPref.setOnPreferenceChangeListener(this);

        mOauthCredentialsPref = findPreference(KEY_OAUTH_CREDENTIALS);
        mOauthCredentialsPref.setOnPreferenceClickListener(this);
        updateOauthCredentialsSummary();

        getChildFragmentManager().setFragmentResultListener(
                REQUEST_KEY_OAUTH_CREDENTIALS, this,
                (requestKey, result) -> updateOauthCredentialsSummary());

        mAboutPref = findPreference(KEY_ABOUT);
        mAboutPref.setOnPreferenceClickListener(this);
        mAboutPref.setSummary(getAppName());

        mOpenSourcePref = findPreference(KEY_OPEN_SOURCE_COMPONENTS);
        mOpenSourcePref.setOnPreferenceClickListener(this);

        mNotificationsPref = findPreference(KEY_NOTIFICATIONS);
        mNotificationsPref.setOnPreferenceChangeListener(this);

        mNotificationIntervalPref = findPreference(KEY_NOTIFICATION_INTERVAL);
        mNotificationIntervalPref.setOnPreferenceChangeListener(this);
    }

    @Override
    public boolean onPreferenceChange(Preference pref, Object newValue) {
        if (pref == mThemePref || pref == mDynamicColorsPref || pref == mAmoledDarkPref) {
            mListener.onThemeChanged();
            return true;
        }
        if (pref == mNotificationsPref) {
            if ((boolean) newValue) {
                NotificationsWorker.createNotificationChannels(getActivity());
                NotificationsWorker.schedule(getContext(),
                        Integer.valueOf(mNotificationIntervalPref.getValue()));
                // On Android 13 and up, notification permissions must be granted manually
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        getActivity().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    getActivity().requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, 0);
                }
            } else {
                NotificationsWorker.cancel(getContext());
            }
            return true;
        }
        if (pref == mNotificationIntervalPref) {
            if (mNotificationsPref.isChecked()) {
                NotificationsWorker.schedule(getContext(), Integer.parseInt((String) newValue));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean onPreferenceClick(Preference pref) {
        if (pref == mOauthCredentialsPref) {
            new OAuthCredentialsDialogFragment()
                    .show(getChildFragmentManager(), "oauth_credentials");
            return true;
        } else if (pref == mAboutPref) {
            boolean loggedIn = Gh4Application.get().isAuthorized();
            AboutDialogFragment.newInstance(getAppName(), loggedIn)
                    .show(getChildFragmentManager(), "about");
            return true;
        } else if (pref == mOpenSourcePref) {
            new OpenSourceComponentListDialogFragment()
                    .show(getChildFragmentManager(), "opensource");
            return true;
        }
        return false;
    }

    private void updateOauthCredentialsSummary() {
        Gh4Application app = Gh4Application.get();
        if (app.hasCustomOauthCredentials()) {
            mOauthCredentialsPref.setSummary(R.string.oauth_credentials_custom);
        } else if (app.isBuildOauthConfigured()) {
            mOauthCredentialsPref.setSummary(R.string.oauth_credentials_default);
        } else {
            mOauthCredentialsPref.setSummary(R.string.oauth_credentials_not_configured);
        }
    }

    private String getAppName() {
        String version = getAppVersion();
        return getString(R.string.app_name) + " v" + version;
    }

    private String getAppVersion() {
        try {
            PackageManager pm = getActivity().getPackageManager();
            PackageInfo packageInfo = pm.getPackageInfo(getActivity().getPackageName(), 0);
            return packageInfo.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            // shouldn't happen
            return "";
        }
    }

    public static class OAuthCredentialsDialogFragment extends DialogFragment {
        private final CompositeDisposable mDisposables = new CompositeDisposable();
        private TextInputEditText mClientIdView;
        private TextInputEditText mClientSecretView;
        private String mPendingExportId;
        private String mPendingExportSecret;
        private char[] mPendingExportPassword;

        private final ActivityResultLauncher<String> mExportLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/json"),
                uri -> {
                    if (uri != null && mPendingExportId != null && mPendingExportSecret != null) {
                        exportCredentials(uri, mPendingExportId, mPendingExportSecret,
                                mPendingExportPassword);
                        mPendingExportPassword = null;
                    }
                });

        private final ActivityResultLauncher<String[]> mImportLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null) {
                        importCredentials(uri);
                    }
                });

        @NonNull
        @Override
        public Dialog onCreateDialog(Bundle savedInstanceState) {
            LayoutInflater inflater = LayoutInflater.from(getContext());
            View view = inflater.inflate(R.layout.oauth_credentials_dialog, null);
            mClientIdView = view.findViewById(R.id.oauth_client_id);
            mClientSecretView = view.findViewById(R.id.oauth_client_secret);

            Gh4Application app = Gh4Application.get();
            if (app.hasCustomOauthCredentials()) {
                mClientIdView.setText(app.getOauthClientId());
                mClientSecretView.setText(app.getOauthClientSecret());
            }

            view.findViewById(R.id.oauth_import_button).setOnClickListener(v ->
                    mImportLauncher.launch(new String[] { "application/json", "text/plain", "*/*" }));

            view.findViewById(R.id.oauth_export_button).setOnClickListener(v -> {
                String id = getTrimmedText(mClientIdView);
                String secret = getTrimmedText(mClientSecretView);
                if (StringUtils.isBlank(id) || StringUtils.isBlank(secret)) {
                    id = app.getOauthClientId();
                    secret = app.getOauthClientSecret();
                }
                if (StringUtils.isBlank(id) || StringUtils.isBlank(secret)) {
                    Toast.makeText(getContext(), R.string.oauth_credentials_incomplete,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                mPendingExportId = id;
                mPendingExportSecret = secret;
                promptForExportPassword();
            });

            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.oauth_credentials)
                    .setView(view)
                    .setPositiveButton(R.string.save, null)
                    .setNegativeButton(R.string.cancel, null);

            if (app.hasCustomOauthCredentials()) {
                builder.setNeutralButton(R.string.clear, (dialog, which) -> {
                    app.setOauthCredentials(null, null);
                    Toast.makeText(getContext(), R.string.oauth_credentials_cleared,
                            Toast.LENGTH_SHORT).show();
                    getParentFragmentManager().setFragmentResult(
                            REQUEST_KEY_OAUTH_CREDENTIALS, new Bundle());
                });
            }

            AlertDialog dialog = builder.create();
            dialog.setOnShowListener(d -> {
                Button saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                saveButton.setOnClickListener(v -> {
                    String id = getTrimmedText(mClientIdView);
                    String secret = getTrimmedText(mClientSecretView);
                    if (StringUtils.isBlank(id) || StringUtils.isBlank(secret)) {
                        Toast.makeText(getContext(), R.string.oauth_credentials_incomplete,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    app.setOauthCredentials(id, secret);
                    Toast.makeText(getContext(), R.string.oauth_credentials_saved,
                            Toast.LENGTH_SHORT).show();
                    getParentFragmentManager().setFragmentResult(
                            REQUEST_KEY_OAUTH_CREDENTIALS, new Bundle());
                    dialog.dismiss();
                });
            });
            return dialog;
        }

        @Override
        public void onDestroy() {
            mDisposables.clear();
            super.onDestroy();
        }

        private void promptForExportPassword() {
            View pwdView = LayoutInflater.from(requireContext())
                    .inflate(R.layout.oauth_password_dialog, null);
            TextView hint = pwdView.findViewById(R.id.password_hint);
            hint.setText(R.string.oauth_export_password_hint);
            TextInputEditText pwdInput = pwdView.findViewById(R.id.oauth_backup_password_input);

            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.oauth_export_password_title)
                    .setView(pwdView)
                    .setPositiveButton(R.string.export_oauth, (dialog, which) -> {
                        String pwd = getTrimmedText(pwdInput);
                        mPendingExportPassword = pwd.isEmpty() ? null : pwd.toCharArray();
                        mExportLauncher.launch("octodroid-oauth.json");
                    })
                    .setNeutralButton(R.string.oauth_export_unencrypted, (dialog, which) -> {
                        mPendingExportPassword = null;
                        mExportLauncher.launch("octodroid-oauth.json");
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }

        private void promptForImportPassword(@NonNull JSONObject encryptedWrapper) {
            Context appContext = requireContext().getApplicationContext();
            View pwdView = LayoutInflater.from(requireContext())
                    .inflate(R.layout.oauth_password_dialog, null);
            TextView hint = pwdView.findViewById(R.id.password_hint);
            hint.setText(R.string.oauth_import_password_hint);
            TextInputEditText pwdInput = pwdView.findViewById(R.id.oauth_backup_password_input);

            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.oauth_import_password_title)
                    .setView(pwdView)
                    .setPositiveButton(R.string.import_oauth, (dialog, which) -> {
                        String pwd = getTrimmedText(pwdInput);
                        if (pwd.isEmpty()) {
                            Toast.makeText(appContext, R.string.oauth_wrong_password,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        mDisposables.add(Single.fromCallable(() -> {
                            JSONObject plain = OAuthBackupCrypto.decrypt(
                                    encryptedWrapper, pwd.toCharArray());
                            return extractPair(plain);
                        }).compose(RxUtils::doInBackground).subscribe(
                                pair -> applyImportedPair(appContext, pair),
                                e -> Toast.makeText(appContext, R.string.oauth_wrong_password,
                                        Toast.LENGTH_LONG).show()));
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }

        private void exportCredentials(@NonNull Uri targetUri, @NonNull String clientId,
                @NonNull String clientSecret, char[] password) {
            Context appContext = requireContext().getApplicationContext();
            mDisposables.add(Completable.fromAction(() -> {
                JSONObject json = new JSONObject();
                json.put("client_id", clientId);
                json.put("client_secret", clientSecret);
                JSONObject outputJson = password != null
                        ? OAuthBackupCrypto.encrypt(json, password) : json;
                try (OutputStream out = appContext.getContentResolver().openOutputStream(targetUri)) {
                    if (out == null) {
                        throw new IllegalStateException("Could not open output stream");
                    }
                    out.write(outputJson.toString(2).getBytes(StandardCharsets.UTF_8));
                }
            }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe(
                    () -> Toast.makeText(appContext, R.string.oauth_exported,
                            Toast.LENGTH_SHORT).show(),
                    e -> Toast.makeText(appContext, R.string.oauth_export_failed,
                            Toast.LENGTH_LONG).show()));
        }

        private void importCredentials(@NonNull Uri sourceUri) {
            Context appContext = requireContext().getApplicationContext();
            mDisposables.add(Single.fromCallable(() -> {
                String content;
                try (InputStream in = appContext.getContentResolver().openInputStream(sourceUri);
                     ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                    if (in == null) {
                        throw new IllegalStateException("Could not open input stream");
                    }
                    byte[] chunk = new byte[1024];
                    int read;
                    while ((read = in.read(chunk)) != -1) {
                        buffer.write(chunk, 0, read);
                    }
                    content = buffer.toString(StandardCharsets.UTF_8.name());
                }
                return new JSONObject(content);
            }).compose(RxUtils::doInBackground).subscribe(json -> {
                if (OAuthBackupCrypto.isEncrypted(json)) {
                    promptForImportPassword(json);
                } else {
                    try {
                        applyImportedPair(appContext, extractPair(json));
                    } catch (IllegalArgumentException e) {
                        Toast.makeText(appContext, R.string.oauth_import_failed,
                                Toast.LENGTH_LONG).show();
                    }
                }
            }, e -> Toast.makeText(appContext, R.string.oauth_import_failed,
                    Toast.LENGTH_LONG).show()));
        }

        private void applyImportedPair(Context appContext, String[] pair) {
            Gh4Application.get().setOauthCredentials(pair[0], pair[1]);
            if (mClientIdView != null) {
                mClientIdView.setText(pair[0]);
            }
            if (mClientSecretView != null) {
                mClientSecretView.setText(pair[1]);
            }
            Toast.makeText(appContext, R.string.oauth_imported, Toast.LENGTH_SHORT).show();
            getParentFragmentManager().setFragmentResult(
                    REQUEST_KEY_OAUTH_CREDENTIALS, new Bundle());
        }

        private static String[] extractPair(JSONObject json) {
            String id = json.optString("client_id", "").trim();
            String secret = json.optString("client_secret", "").trim();
            if (StringUtils.isBlank(id) || StringUtils.isBlank(secret)) {
                throw new IllegalArgumentException("Missing client_id or client_secret");
            }
            return new String[] { id, secret };
        }

        private static String getTrimmedText(TextInputEditText view) {
            return view != null && view.getText() != null
                    ? view.getText().toString().trim() : "";
        }
    }

    public static class AboutDialogFragment extends DialogFragment {
        public static AboutDialogFragment newInstance(String title, boolean loggedIn) {
            AboutDialogFragment f = new AboutDialogFragment();
            Bundle args = new Bundle();
            args.putString("title", title);
            args.putBoolean("loggedIn", loggedIn);
            f.setArguments(args);
            return f;
        }

        @NonNull
        @Override
        public Dialog onCreateDialog(Bundle savedInstanceState) {
            String title = getArguments().getString("title");
            boolean loggedIn = getArguments().getBoolean("loggedIn");
            Context context = requireContext();
            View view = LayoutInflater.from(context).inflate(R.layout.about_dialog, null);

            TextView tvCopyright = view.findViewById(R.id.copyright);
            tvCopyright.setText(R.string.copyright_notice);

            View.OnClickListener clickListener = v -> {
                int id = v.getId();
                if (id == R.id.btn_by_email) {
                    Intent sendIntent = new Intent(Intent.ACTION_SEND);
                    sendIntent.putExtra(Intent.EXTRA_EMAIL, new String[] {
                            context.getString(R.string.my_email)
                    });
                    sendIntent.setType("message/rfc822");
                    Intent chooserIntent = Intent.createChooser(sendIntent,
                            context.getString(R.string.send_email_title));
                    context.startActivity(chooserIntent);
                } else if (id == R.id.btn_by_gh4a) {
                    Intent intent = IssueListActivity.makeIntent(context,
                            context.getString(R.string.my_username),
                            context.getString(R.string.my_repo));
                    context.startActivity(intent);
                } else if (id == R.id.btn_gh4a) {
                    Intent intent = RepositoryActivity.makeIntent(context,
                            context.getString(R.string.my_username),
                            context.getString(R.string.my_repo));
                    context.startActivity(intent);
                }
            };

            view.findViewById(R.id.btn_by_email).setOnClickListener(clickListener);
            View newIssueButton = view.findViewById(R.id.btn_by_gh4a);
            if (loggedIn) {
                newIssueButton.setOnClickListener(clickListener);
            } else {
                newIssueButton.setVisibility(View.GONE);
            }
            view.findViewById(R.id.btn_gh4a).setOnClickListener(clickListener);

            return new MaterialAlertDialogBuilder(context)
                    .setTitle(title)
                    .setView(view)
                    .setPositiveButton(R.string.ok, null)
                    .create();
        }
    }

    public static class OpenSourceComponentListDialogFragment extends DialogFragment {
        @NonNull
        @Override
        public Dialog onCreateDialog(Bundle savedInstanceState) {
            LayoutInflater inflater = LayoutInflater.from(getContext());
            RecyclerView rv = (RecyclerView) inflater.inflate(R.layout.open_source_component_list, null);
            rv.setLayoutManager(new LinearLayoutManager(getContext()));
            rv.setAdapter(new OpenSourceComponentAdapter(getContext()));

            return new MaterialAlertDialogBuilder(requireContext())
                    .setView(rv)
                    .setTitle(R.string.open_source_components)
                    .setPositiveButton(R.string.ok, null)
                    .create();
        }
    }

    private static class OpenSourceComponentAdapter extends RecyclerView.Adapter<OpenSourceComponentViewHolder> {
        private static final String[][] COMPONENTS = new String[][] {
            { "android-gif-drawable", "https://github.com/koral--/android-gif-drawable" },
            { "AndroidSVG", "https://github.com/BigBadaboom/androidsvg" },
            { "AndroidX", "https://github.com/androidx/androidx" },
            { "emoji-java", "https://github.com/vdurmont/emoji-java" },
            { "GitHubSdk", "https://github.com/maniac103/GitHubSdk" },
            { "HoloColorPicker", "https://github.com/LarsWerkman/HoloColorPicker" },
            { "MarkdownEdit", "https://github.com/Tunous/MarkdownEdit" },
            { "Material Design Icons", "https://github.com/google/material-design-icons" },
            { "PrettyTime", "https://github.com/ocpsoft/prettytime" },
            { "Recycler Fast Scroll", "https://github.com/pluscubed/recycler-fast-scroll" },
            { "Retrofit", "https://github.com/square/retrofit" },
            { "RxAndroid", "https://github.com/ReactiveX/RxAndroid" },
            { "RxJava", "https://github.com/ReactiveX/RxJava" },
            { "RxLoader", "https://github.com/maniac103/RxLoader" },
            { "SmoothProgressBar", "https://github.com/castorflex/SmoothProgressBar" },
        };

        private final LayoutInflater mInflater;

        public OpenSourceComponentAdapter(Context context) {
            mInflater = LayoutInflater.from(context);
        }

        @NonNull
        @Override
        public OpenSourceComponentViewHolder onCreateViewHolder(
                @NonNull ViewGroup parent, int viewType) {
            View itemView = mInflater.inflate(R.layout.open_source_component_item, parent, false);
            return new OpenSourceComponentViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull OpenSourceComponentViewHolder holder, int position) {
            final String[] item = COMPONENTS[position];
            holder.bind(item[0], item[1]);
        }

        @Override
        public int getItemCount() {
            return COMPONENTS.length;
        }
    }

    private static class OpenSourceComponentViewHolder extends RecyclerView.ViewHolder {
        private final TextView mTitleView;
        private final TextView mUrlView;

        public OpenSourceComponentViewHolder(@NonNull View itemView) {
            super(itemView);
            mTitleView = itemView.findViewById(R.id.title);
            mUrlView = itemView.findViewById(R.id.url);
        }

        public void bind(String title, String url) {
            mTitleView.setText(title);
            mUrlView.setText(url);
        }
    }
}
