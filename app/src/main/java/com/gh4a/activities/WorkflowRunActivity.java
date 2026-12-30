package com.gh4a.activities;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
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

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import io.reactivex.android.schedulers.AndroidSchedulers;

public class WorkflowRunActivity extends BaseActivity {
    private static final String EXTRA_OWNER = "owner";
    private static final String EXTRA_REPO = "repo";
    private static final String EXTRA_RUN_ID = "run_id";
    private static final String EXTRA_WORKFLOW_NAME = "workflow_name";
    private static final String EXTRA_RUN_NUMBER = "run_number";
    private static final String EXTRA_HTML_URL = "html_url";

    public static Intent makeIntent(Context context, String owner, String repo, long runId,
            String workflowName, int runNumber, String htmlUrl) {
        return new Intent(context, WorkflowRunActivity.class)
                .putExtra(EXTRA_OWNER, owner)
                .putExtra(EXTRA_REPO, repo)
                .putExtra(EXTRA_RUN_ID, runId)
                .putExtra(EXTRA_WORKFLOW_NAME, workflowName)
                .putExtra(EXTRA_RUN_NUMBER, runNumber)
                .putExtra(EXTRA_HTML_URL, htmlUrl);
    }

    private String mOwner;
    private String mRepo;
    private long mRunId;
    private String mWorkflowName;
    private int mRunNumber;
    private String mHtmlUrl;
    private JobAdapter mAdapter;
    private TextView mEmptyView;

    @Override
    protected void onInitExtras(Bundle extras) {
        super.onInitExtras(extras);
        mOwner = extras.getString(EXTRA_OWNER);
        mRepo = extras.getString(EXTRA_REPO);
        mRunId = extras.getLong(EXTRA_RUN_ID);
        mWorkflowName = extras.getString(EXTRA_WORKFLOW_NAME, "Workflow");
        mRunNumber = extras.getInt(EXTRA_RUN_NUMBER);
        mHtmlUrl = extras.getString(EXTRA_HTML_URL, "");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.simple_list);

        mEmptyView = findViewById(android.R.id.empty);
        RecyclerView recyclerView = findViewById(R.id.list);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new JobAdapter();
        recyclerView.setAdapter(mAdapter);

        loadJobs();
    }

    @Nullable
    @Override
    protected String getActionBarTitle() {
        return getString(R.string.actions_run_title, mWorkflowName, mRunNumber);
    }

    @Nullable
    @Override
    protected String getActionBarSubtitle() {
        return mOwner + "/" + mRepo;
    }

    @Nullable
    @Override
    protected Uri getActivityUri() {
        if (!StringUtils.isBlank(mHtmlUrl)) {
            return Uri.parse(mHtmlUrl);
        }
        return IntentUtils.createBaseUriForRepo(mOwner, mRepo)
                .appendPath("actions")
                .appendPath("runs")
                .appendPath(String.valueOf(mRunId))
                .build();
    }

    @Override
    protected Intent navigateUp() {
        return WorkflowRunListActivity.makeIntent(this, mOwner, mRepo);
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
            IntentUtils.share(this, getActionBarTitle(), getActivityUri());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onRefresh() {
        loadJobs();
        super.onRefresh();
    }

    private void loadJobs() {
        setContentShown(false);
        String url = "https://api.github.com/repos/" + mOwner + "/" + mRepo
                + "/actions/runs/" + mRunId + "/jobs?per_page=100";
        registerTemporarySubscription(GraphQlClient.getJson(url)
                .map(json -> {
                    List<JobItem> items = new ArrayList<>();
                    JSONArray jobs = json.optJSONArray("jobs");
                    if (jobs == null) {
                        return items;
                    }
                    for (int i = 0; i < jobs.length(); i++) {
                        JSONObject j = jobs.optJSONObject(i);
                        if (j == null) {
                            continue;
                        }
                        List<StepItem> steps = new ArrayList<>();
                        JSONArray stepsJson = j.optJSONArray("steps");
                        if (stepsJson != null) {
                            for (int s = 0; s < stepsJson.length(); s++) {
                                JSONObject st = stepsJson.optJSONObject(s);
                                if (st == null) {
                                    continue;
                                }
                                steps.add(new StepItem(
                                        st.optString("name", "Step"),
                                        st.optString("status", ""),
                                        st.isNull("conclusion") ? "" : st.optString("conclusion", ""),
                                        formatDuration(this, st.optString("started_at", ""),
                                                st.optString("completed_at", ""))
                                ));
                            }
                        }
                        items.add(new JobItem(
                                j.optString("name", "Job"),
                                j.optString("status", ""),
                                j.isNull("conclusion") ? "" : j.optString("conclusion", ""),
                                formatDuration(this, j.optString("started_at", ""),
                                        j.optString("completed_at", "")),
                                steps
                        ));
                    }
                    return items;
                })
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(items -> {
                    mAdapter.setItems(items);
                    mEmptyView.setText(R.string.actions_no_jobs);
                    setContentShown(true);
                    setContentEmpty(items.isEmpty());
                }, this::handleLoadFailure));
    }

    private static String formatDuration(Context ctx, String startIso, String endIso) {
        if (StringUtils.isBlank(startIso) || StringUtils.isBlank(endIso)) {
            return "";
        }
        try {
            long secs = Math.max(0, Duration.between(
                    Instant.parse(startIso), Instant.parse(endIso)).getSeconds());
            if (secs >= 60) {
                return ctx.getString(R.string.actions_duration_min, secs / 60, secs % 60);
            }
            return ctx.getString(R.string.actions_duration_sec, secs);
        } catch (Exception e) {
            return "";
        }
    }

    private static class StepItem {
        final String name;
        final String status;
        final String conclusion;
        final String duration;

        StepItem(String name, String status, String conclusion, String duration) {
            this.name = name;
            this.status = status;
            this.conclusion = conclusion;
            this.duration = duration;
        }
    }

    private static class JobItem {
        final String name;
        final String status;
        final String conclusion;
        final String duration;
        final List<StepItem> steps;

        JobItem(String name, String status, String conclusion, String duration, List<StepItem> steps) {
            this.name = name;
            this.status = status;
            this.conclusion = conclusion;
            this.duration = duration;
            this.steps = steps;
        }
    }

    private static class JobAdapter extends RecyclerView.Adapter<JobAdapter.VH> {
        private final List<JobItem> mItems = new ArrayList<>();

        void setItems(List<JobItem> items) {
            mItems.clear();
            mItems.addAll(items);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.row_workflow_job, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            JobItem job = mItems.get(position);
            Context ctx = h.itemView.getContext();
            WorkflowRunListActivity.applyStatusIcon(h.statusIcon, job.status, job.conclusion);
            h.jobName.setText(job.name);
            h.jobDuration.setText(job.duration);

            h.stepsContainer.removeAllViews();
            int iconSize = (int) TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, 16, ctx.getResources().getDisplayMetrics());
            int padV = (int) TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, 4, ctx.getResources().getDisplayMetrics());
            int textColor = UiUtils.resolveColor(ctx, com.google.android.material.R.attr.colorOnSurface);
            int subColor = UiUtils.resolveColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant);

            for (StepItem step : job.steps) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, padV, 0, padV);

                ImageView icon = new ImageView(ctx);
                LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconSize, iconSize);
                iconLp.setMarginEnd(iconSize / 2);
                icon.setLayoutParams(iconLp);
                WorkflowRunListActivity.applyStatusIcon(icon, step.status, step.conclusion);
                row.addView(icon);

                TextView nameView = new TextView(ctx);
                nameView.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                nameView.setText(step.name);
                nameView.setTextColor(textColor);
                nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                row.addView(nameView);

                if (!StringUtils.isBlank(step.duration)) {
                    TextView durView = new TextView(ctx);
                    durView.setText(step.duration);
                    durView.setTextColor(subColor);
                    durView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    row.addView(durView);
                }

                h.stepsContainer.addView(row);
            }
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final ImageView statusIcon;
            final TextView jobName;
            final TextView jobDuration;
            final LinearLayout stepsContainer;

            VH(View v) {
                super(v);
                statusIcon = v.findViewById(R.id.status_icon);
                jobName = v.findViewById(R.id.job_name);
                jobDuration = v.findViewById(R.id.job_duration);
                stepsContainer = v.findViewById(R.id.steps_container);
            }
        }
    }
}
