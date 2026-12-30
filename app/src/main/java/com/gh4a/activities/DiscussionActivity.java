package com.gh4a.activities;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.text.HtmlCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.gh4a.BaseActivity;
import com.gh4a.R;
import com.gh4a.utils.GraphQlClient;
import com.gh4a.utils.IntentUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.android.schedulers.AndroidSchedulers;

public class DiscussionActivity extends BaseActivity {
    private static final String EXTRA_OWNER = "owner";
    private static final String EXTRA_REPO = "repo";
    private static final String EXTRA_NUMBER = "number";
    private static final String EXTRA_TITLE = "title";

    private static final String QUERY_DISCUSSION =
            "query($owner:String!, $name:String!, $number:Int!) {" +
            "  repository(owner:$owner, name:$name) {" +
            "    discussion(number:$number) {" +
            "      number title url bodyHTML createdAt isAnswered" +
            "      author { login }" +
            "      answer { id }" +
            "      comments(first:50) {" +
            "        nodes {" +
            "          id bodyHTML createdAt" +
            "          author { login }" +
            "          replies(first:20) {" +
            "            nodes {" +
            "              id bodyHTML createdAt" +
            "              author { login }" +
            "            }" +
            "          }" +
            "        }" +
            "      }" +
            "    }" +
            "  }" +
            "}";

    public static Intent makeIntent(Context context, String owner, String repo, int number, String title) {
        return new Intent(context, DiscussionActivity.class)
                .putExtra(EXTRA_OWNER, owner)
                .putExtra(EXTRA_REPO, repo)
                .putExtra(EXTRA_NUMBER, number)
                .putExtra(EXTRA_TITLE, title);
    }

    private String mOwner;
    private String mRepo;
    private int mNumber;
    private String mTitle;
    private CommentAdapter mAdapter;

    @Override
    protected void onInitExtras(Bundle extras) {
        super.onInitExtras(extras);
        mOwner = extras.getString(EXTRA_OWNER);
        mRepo = extras.getString(EXTRA_REPO);
        mNumber = extras.getInt(EXTRA_NUMBER);
        mTitle = extras.getString(EXTRA_TITLE, "");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.simple_list);

        RecyclerView recyclerView = findViewById(R.id.list);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new CommentAdapter();
        recyclerView.setAdapter(mAdapter);

        loadDiscussion();
    }

    @Nullable
    @Override
    protected String getActionBarTitle() {
        return getString(R.string.discussion_number, mNumber);
    }

    @Nullable
    @Override
    protected String getActionBarSubtitle() {
        return mOwner + "/" + mRepo;
    }

    @Nullable
    @Override
    protected Uri getActivityUri() {
        return IntentUtils.createBaseUriForRepo(mOwner, mRepo)
                .appendPath("discussions")
                .appendPath(String.valueOf(mNumber))
                .build();
    }

    @Override
    protected Intent navigateUp() {
        return DiscussionListActivity.makeIntent(this, mOwner, mRepo);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.simple_browser_menu, menu);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.browser) {
            IntentUtils.launchBrowser(this, getActivityUri());
            return true;
        } else if (id == R.id.share) {
            IntentUtils.share(this, mTitle, getActivityUri());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onRefresh() {
        loadDiscussion();
        super.onRefresh();
    }

    private void loadDiscussion() {
        setContentShown(false);
        JSONObject vars = new JSONObject();
        try {
            vars.put("owner", mOwner);
            vars.put("name", mRepo);
            vars.put("number", mNumber);
        } catch (Exception ignored) {
        }

        registerTemporarySubscription(GraphQlClient.execute(QUERY_DISCUSSION, vars)
                .map(data -> {
                    List<CommentEntry> entries = new ArrayList<>();
                    JSONObject repo = data.optJSONObject("repository");
                    JSONObject disc = repo != null ? repo.optJSONObject("discussion") : null;
                    if (disc == null) {
                        return entries;
                    }
                    String answerId = disc.optJSONObject("answer") != null
                            ? disc.optJSONObject("answer").optString("id", "") : "";
                    JSONObject author = disc.optJSONObject("author");
                    String title = disc.optString("title", mTitle);
                    String bodyHtml = "<h3>" + android.text.TextUtils.htmlEncode(title) + "</h3>"
                            + disc.optString("bodyHTML", "");
                    entries.add(new CommentEntry(
                            author != null ? author.optString("login", "ghost") : "ghost",
                            disc.optString("createdAt", ""),
                            bodyHtml,
                            false,
                            false
                    ));

                    JSONObject comments = disc.optJSONObject("comments");
                    JSONArray nodes = comments != null ? comments.optJSONArray("nodes") : null;
                    if (nodes != null) {
                        for (int i = 0; i < nodes.length(); i++) {
                            JSONObject c = nodes.optJSONObject(i);
                            if (c == null) {
                                continue;
                            }
                            String cid = c.optString("id", "");
                            JSONObject ca = c.optJSONObject("author");
                            entries.add(new CommentEntry(
                                    ca != null ? ca.optString("login", "ghost") : "ghost",
                                    c.optString("createdAt", ""),
                                    c.optString("bodyHTML", ""),
                                    !answerId.isEmpty() && answerId.equals(cid),
                                    false
                            ));
                            JSONObject replies = c.optJSONObject("replies");
                            JSONArray rNodes = replies != null ? replies.optJSONArray("nodes") : null;
                            if (rNodes != null) {
                                for (int j = 0; j < rNodes.length(); j++) {
                                    JSONObject r = rNodes.optJSONObject(j);
                                    if (r == null) {
                                        continue;
                                    }
                                    JSONObject ra = r.optJSONObject("author");
                                    entries.add(new CommentEntry(
                                            ra != null ? ra.optString("login", "ghost") : "ghost",
                                            r.optString("createdAt", ""),
                                            r.optString("bodyHTML", ""),
                                            false,
                                            true
                                    ));
                                }
                            }
                        }
                    }
                    return entries;
                })
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(entries -> {
                    mAdapter.setEntries(entries);
                    setContentShown(true);
                    setContentEmpty(entries.isEmpty());
                }, this::handleLoadFailure));
    }

    private static class CommentEntry {
        final String author;
        final String createdAt;
        final String bodyHtml;
        final boolean isAnswer;
        final boolean isReply;

        CommentEntry(String author, String createdAt, String bodyHtml, boolean isAnswer, boolean isReply) {
            this.author = author;
            this.createdAt = createdAt;
            this.bodyHtml = bodyHtml;
            this.isAnswer = isAnswer;
            this.isReply = isReply;
        }
    }

    private static class CommentAdapter extends RecyclerView.Adapter<CommentAdapter.VH> {
        private final List<CommentEntry> mEntries = new ArrayList<>();

        void setEntries(List<CommentEntry> entries) {
            mEntries.clear();
            mEntries.addAll(entries);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.row_discussion_comment, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            CommentEntry e = mEntries.get(position);
            Context ctx = h.itemView.getContext();
            h.author.setText(e.author);
            h.date.setText(DiscussionListActivity.formatRelativeTime(ctx, e.createdAt));
            h.answerBadge.setVisibility(e.isAnswer ? View.VISIBLE : View.GONE);
            h.body.setText(HtmlCompat.fromHtml(e.bodyHtml, HtmlCompat.FROM_HTML_MODE_COMPACT));
            h.body.setMovementMethod(LinkMovementMethod.getInstance());

            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) h.itemView.getLayoutParams();
            int baseMargin = ctx.getResources().getDimensionPixelSize(R.dimen.card_margin);
            lp.setMarginStart(e.isReply ? baseMargin * 3 : baseMargin);
            h.itemView.setLayoutParams(lp);
        }

        @Override
        public int getItemCount() {
            return mEntries.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final TextView author;
            final TextView answerBadge;
            final TextView date;
            final TextView body;

            VH(View v) {
                super(v);
                author = v.findViewById(R.id.author);
                answerBadge = v.findViewById(R.id.answer_badge);
                date = v.findViewById(R.id.date);
                body = v.findViewById(R.id.body);
            }
        }
    }
}
