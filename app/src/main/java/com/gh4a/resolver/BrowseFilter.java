package com.gh4a.resolver;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.gh4a.R;
import com.gh4a.utils.IntentUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BrowseFilter extends AppCompatActivity {
    private static final String EXTRA_INITIAL_COMMENT = "initial_comment";
    private static final Pattern GITHUB_URL_PATTERN = Pattern.compile(
            "https?://(?:gist\\.|blog\\.)?github\\.com/\\S+",
            Pattern.CASE_INSENSITIVE);

    public static Intent makeRedirectionIntent(Context context, Uri uri,
            IntentUtils.InitialCommentMarker initialComment) {
        Intent intent = new Intent(context, BrowseFilter.class);
        intent.setData(uri);
        intent.putExtra(EXTRA_INITIAL_COMMENT, initialComment);
        return intent;
    }

    public void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.TransparentTheme);

        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        Uri uri = intent.getData();
        if (uri == null && Intent.ACTION_SEND.equals(intent.getAction())) {
            uri = extractGitHubUri(intent.getStringExtra(Intent.EXTRA_TEXT));
            if (uri == null) {
                Toast.makeText(this, R.string.no_github_url_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
        }
        if (uri == null) {
            finish();
            return;
        }

        int flags = intent.getFlags() & ~Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS;
        if ((flags & (Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NEW_DOCUMENT)) != 0) {
            flags |= Intent.FLAG_ACTIVITY_MULTIPLE_TASK;
        }
        IntentUtils.InitialCommentMarker initialComment =
                intent.getParcelableExtra(EXTRA_INITIAL_COMMENT);

        LinkParser.ParseResult result = LinkParser.parseUri(this, uri, initialComment);
        if (result == null) {
            IntentUtils.launchBrowser(this, uri, flags);
            finish();
            return;
        }

        if (result.intent != null) {
            startActivity(result.intent.setFlags(flags));
            finish();
            return;
        }

        result.loadTask.setIntentFlags(flags);
        result.loadTask.setCompletionCallback(this::finish);
        result.loadTask.execute();
    }

    private static Uri extractGitHubUri(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = GITHUB_URL_PATTERN.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        String url = matcher.group();
        while (!url.isEmpty()) {
            char last = url.charAt(url.length() - 1);
            if (last == '.' || last == ',' || last == ')' || last == ']'
                    || last == ';' || last == ':' || last == '>' || last == '"' || last == '\'') {
                url = url.substring(0, url.length() - 1);
            } else {
                break;
            }
        }
        return Uri.parse(url);
    }
}
