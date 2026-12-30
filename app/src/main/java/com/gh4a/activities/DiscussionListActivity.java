package com.gh4a.activities;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.gh4a.BaseActivity;
import com.gh4a.Gh4Application;
import com.gh4a.R;
import com.gh4a.utils.GraphQlClient;
import com.gh4a.utils.IntentUtils;
import com.gh4a.utils.StringUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.reactivex.android.schedulers.AndroidSchedulers;

public class DiscussionListActivity extends BaseActivity {
    private static final String EXTRA_OWNER = "owner";
    private static final String EXTRA_REPO = "repo";

    private static final String QUERY_DISCUSSIONS =
            "query($owner:String!, $name:String!) {" +
            "  repository(owner:$owner, name:$name) {" +
            "    discussions(first:30, orderBy:{field:UPDATED_AT, direction:DESC}) {" +
            "      nodes {" +
            "        number title url updatedAt isAnswered upvoteCount" +
            "        author { login }" +
            "        category { name }" +
            "        comments { totalCount }" +
            "      }" +
            "    }" +
            "  }" +
            "}";

    public static Intent makeIntent(Context context, String owner, String repo) {
        return new Intent(context, DiscussionListActivity.class)
                .putExtra(EXTRA_OWNER, owner)
                .putExtra(EXTRA_REPO, repo);
    }

    private String mOwner;
    private String mRepo;
    private DiscussionAdapter mAdapter;
    private TextView mEmptyView;

    @Override
    protected void onInitExtras(Bundle extras) {
        super.onInitExtras(extras);
        mOwner = extras.getString(EXTRA_OWNER);
        mRepo = extras.getString(EXTRA_REPO);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.simple_list);

        mEmptyView = findViewById(android.R.id.empty);
        RecyclerView recyclerView = findViewById(R.id.list);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new DiscussionAdapter(item ->
                startActivity(DiscussionActivity.makeIntent(this, mOwner, mRepo, item.number, item.title)));
        recyclerView.setAdapter(mAdapter);

        loadDiscussions();
    }

    @Nullable
    @Override
    protected String getActionBarTitle() {
        return getString(R.string.repo_discussions);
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
                .build();
    }

    @Override
    protected Intent navigateUp() {
        return RepositoryActivity.makeIntent(this, mOwner, mRepo);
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
            IntentUtils.share(this, mOwner + "/" + mRepo + " Discussions", getActivityUri());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onRefresh() {
        loadDiscussions();
        super.onRefresh();
    }

    private void loadDiscussions() {
        if (!Gh4Application.get().isAuthorized()) {
            mEmptyView.setText(R.string.discussions_auth_required);
            setContentShown(true);
            setContentEmpty(true);
            return;
        }
        setContentShown(false);
        JSONObject vars = new JSONObject();
        try {
            vars.put("owner", mOwner);
            vars.put("name", mRepo);
        } catch (Exception ignored) {
        }

        registerTemporarySubscription(GraphQlClient.execute(QUERY_DISCUSSIONS, vars)
                .map(data -> {
                    List<DiscussionItem> items = new ArrayList<>();
                    JSONObject repo = data.optJSONObject("repository");
                    if (repo == null) {
                        return items;
                    }
                    JSONObject disc = repo.optJSONObject("discussions");
                    JSONArray nodes = disc != null ? disc.optJSONArray("nodes") : null;
                    if (nodes == null) {
                        return items;
                    }
                    for (int i = 0; i < nodes.length(); i++) {
                        JSONObject n = nodes.optJSONObject(i);
                        if (n == null) {
                            continue;
                        }
                        JSONObject author = n.optJSONObject("author");
                        JSONObject category = n.optJSONObject("category");
                        JSONObject comments = n.optJSONObject("comments");
                        items.add(new DiscussionItem(
                                n.optInt("number"),
                                n.optString("title"),
                                author != null ? author.optString("login", "ghost") : "ghost",
                                category != null ? category.optString("name", "") : "",
                                n.optString("updatedAt", ""),
                                n.optBoolean("isAnswered"),
                                comments != null ? comments.optInt("totalCount") : 0,
                                n.optInt("upvoteCount")
                        ));
                    }
                    return items;
                })
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(items -> {
                    mAdapter.setItems(items);
                    mEmptyView.setText(R.string.discussions_empty);
                    setContentShown(true);
                    setContentEmpty(items.isEmpty());
                }, this::handleLoadFailure));
    }

    private static class DiscussionItem {
        final int number;
        final String title;
        final String author;
        final String category;
        final String updatedAt;
        final boolean isAnswered;
        final int commentCount;
        final int upvoteCount;

        DiscussionItem(int number, String title, String author, String category,
                String updatedAt, boolean isAnswered, int commentCount, int upvoteCount) {
            this.number = number;
            this.title = title;
            this.author = author;
            this.category = category;
            this.updatedAt = updatedAt;
            this.isAnswered = isAnswered;
            this.commentCount = commentCount;
            this.upvoteCount = upvoteCount;
        }
    }

    private interface OnDiscussionClickListener {
        void onClick(DiscussionItem item);
    }

    private static class DiscussionAdapter extends RecyclerView.Adapter<DiscussionAdapter.VH> {
        private final List<DiscussionItem> mItems = new ArrayList<>();
        private final OnDiscussionClickListener mListener;

        DiscussionAdapter(OnDiscussionClickListener listener) {
            mListener = listener;
        }

        void setItems(List<DiscussionItem> items) {
            mItems.clear();
            mItems.addAll(items);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.row_discussion, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            DiscussionItem item = mItems.get(position);
            Context ctx = h.itemView.getContext();
            h.category.setText(item.category);
            h.category.setVisibility(StringUtils.isBlank(item.category) ? View.GONE : View.VISIBLE);
            h.answered.setVisibility(item.isAnswered ? View.VISIBLE : View.GONE);
            h.number.setText("#" + item.number);
            h.title.setText(item.title);

            String when = formatRelativeTime(ctx, item.updatedAt);
            String meta = item.author + " • " + when + " • "
                    + ctx.getString(R.string.discussion_comments_count, item.commentCount);
            if (item.upvoteCount > 0) {
                meta += " • ▲ " + item.upvoteCount;
            }
            h.meta.setText(meta);
            h.itemView.setOnClickListener(v -> mListener.onClick(item));
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final TextView category;
            final TextView answered;
            final TextView number;
            final TextView title;
            final TextView meta;

            VH(View v) {
                super(v);
                category = v.findViewById(R.id.category);
                answered = v.findViewById(R.id.answered_badge);
                number = v.findViewById(R.id.number);
                title = v.findViewById(R.id.title);
                meta = v.findViewById(R.id.meta);
            }
        }
    }

    static String formatRelativeTime(Context ctx, String isoDate) {
        if (StringUtils.isBlank(isoDate)) {
            return "";
        }
        try {
            Date date = Date.from(Instant.parse(isoDate));
            return StringUtils.formatRelativeTime(ctx, date, false).toString();
        } catch (Exception e) {
            return isoDate;
        }
    }
}
