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
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.gh4a.BaseActivity;
import com.gh4a.R;
import com.gh4a.utils.GraphQlClient;
import com.gh4a.utils.IntentUtils;
import com.gh4a.utils.StringUtils;
import com.gh4a.utils.UiUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.android.schedulers.AndroidSchedulers;

public class WorkflowRunListActivity extends BaseActivity {
    private static final String EXTRA_OWNER = "owner";
    private static final String EXTRA_REPO = "repo";

    public static Intent makeIntent(Context context, String owner, String repo) {
        return new Intent(context, WorkflowRunListActivity.class)
                .putExtra(EXTRA_OWNER, owner)
                .putExtra(EXTRA_REPO, repo);
    }

    private String mOwner;
    private String mRepo;
    private RunAdapter mAdapter;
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
        mAdapter = new RunAdapter(run ->
                startActivity(WorkflowRunActivity.makeIntent(
                        this, mOwner, mRepo, run.id, run.name, run.runNumber, run.htmlUrl)));
        recyclerView.setAdapter(mAdapter);

        loadRuns();
    }

    @Nullable
    @Override
    protected String getActionBarTitle() {
        return getString(R.string.repo_actions);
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
                .appendPath("actions")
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
            IntentUtils.share(this, mOwner + "/" + mRepo + " Actions", getActivityUri());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onRefresh() {
        loadRuns();
        super.onRefresh();
    }

    private void loadRuns() {
        setContentShown(false);
        String url = "https://api.github.com/repos/" + mOwner + "/" + mRepo
                + "/actions/runs?per_page=30";
        registerTemporarySubscription(GraphQlClient.getJson(url)
                .map(json -> {
                    List<WorkflowRunItem> items = new ArrayList<>();
                    JSONArray runs = json.optJSONArray("workflow_runs");
                    if (runs == null) {
                        return items;
                    }
                    for (int i = 0; i < runs.length(); i++) {
                        JSONObject r = runs.optJSONObject(i);
                        if (r == null) {
                            continue;
                        }
                        JSONObject actor = r.optJSONObject("actor");
                        String title = r.optString("display_title", "");
                        if (StringUtils.isBlank(title)) {
                            title = r.optString("name", "Workflow");
                        }
                        items.add(new WorkflowRunItem(
                                r.optLong("id"),
                                r.optInt("run_number"),
                                r.optString("name", "Workflow"),
                                title,
                                r.optString("head_branch", ""),
                                r.optString("event", ""),
                                actor != null ? actor.optString("login", "") : "",
                                r.optString("status", ""),
                                r.isNull("conclusion") ? "" : r.optString("conclusion", ""),
                                r.optString("created_at", ""),
                                r.optString("html_url", "")
                        ));
                    }
                    return items;
                })
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(items -> {
                    mAdapter.setItems(items);
                    mEmptyView.setText(R.string.actions_empty);
                    setContentShown(true);
                    setContentEmpty(items.isEmpty());
                }, this::handleLoadFailure));
    }

    static void applyStatusIcon(ImageView icon, String status, String conclusion) {
        Context ctx = icon.getContext();
        int drawableRes;
        int colorAttr;
        if ("completed".equals(status)) {
            if ("success".equals(conclusion)) {
                drawableRes = R.drawable.icon_check_circle;
                colorAttr = R.attr.colorCommitAddition;
            } else if ("failure".equals(conclusion) || "timed_out".equals(conclusion)
                    || "startup_failure".equals(conclusion)) {
                drawableRes = R.drawable.icon_error_circle;
                colorAttr = R.attr.colorCommitDeletion;
            } else {
                drawableRes = R.drawable.icon_schedule;
                colorAttr = R.attr.colorPullRequestDraft;
            }
        } else {
            drawableRes = R.drawable.icon_schedule;
            colorAttr = androidx.appcompat.R.attr.colorPrimary;
        }
        icon.setImageResource(drawableRes);
        icon.setColorFilter(UiUtils.resolveColor(ctx, colorAttr));
    }

    private static class WorkflowRunItem {
        final long id;
        final int runNumber;
        final String name;
        final String title;
        final String branch;
        final String event;
        final String actor;
        final String status;
        final String conclusion;
        final String createdAt;
        final String htmlUrl;

        WorkflowRunItem(long id, int runNumber, String name, String title, String branch,
                String event, String actor, String status, String conclusion,
                String createdAt, String htmlUrl) {
            this.id = id;
            this.runNumber = runNumber;
            this.name = name;
            this.title = title;
            this.branch = branch;
            this.event = event;
            this.actor = actor;
            this.status = status;
            this.conclusion = conclusion;
            this.createdAt = createdAt;
            this.htmlUrl = htmlUrl;
        }
    }

    private interface OnRunClickListener {
        void onClick(WorkflowRunItem run);
    }

    private static class RunAdapter extends RecyclerView.Adapter<RunAdapter.VH> {
        private final List<WorkflowRunItem> mItems = new ArrayList<>();
        private final OnRunClickListener mListener;

        RunAdapter(OnRunClickListener listener) {
            mListener = listener;
        }

        void setItems(List<WorkflowRunItem> items) {
            mItems.clear();
            mItems.addAll(items);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.row_workflow_run, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            WorkflowRunItem run = mItems.get(position);
            Context ctx = h.itemView.getContext();
            applyStatusIcon(h.statusIcon, run.status, run.conclusion);
            h.title.setText(run.title);
            String sub = ctx.getString(R.string.actions_run_title, run.name, run.runNumber);
            if (!StringUtils.isBlank(run.branch)) {
                sub += " • " + run.branch;
            }
            h.subtitle.setText(sub);
            String state = !StringUtils.isBlank(run.conclusion) ? run.conclusion : run.status;
            String when = DiscussionListActivity.formatRelativeTime(ctx, run.createdAt);
            h.meta.setText(run.event + " • " + run.actor + " • " + when + " • " + state);
            h.itemView.setOnClickListener(v -> mListener.onClick(run));
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final ImageView statusIcon;
            final TextView title;
            final TextView subtitle;
            final TextView meta;

            VH(View v) {
                super(v);
                statusIcon = v.findViewById(R.id.status_icon);
                title = v.findViewById(R.id.title);
                subtitle = v.findViewById(R.id.subtitle);
                meta = v.findViewById(R.id.meta);
            }
        }
    }
}
