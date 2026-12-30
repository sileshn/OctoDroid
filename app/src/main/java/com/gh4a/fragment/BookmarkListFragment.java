package com.gh4a.fragment;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.CursorLoader;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.gh4a.BaseActivity;
import com.gh4a.R;
import com.gh4a.adapter.BookmarkAdapter;
import com.gh4a.db.BookmarksProvider;
import com.gh4a.resolver.BrowseFilter;
import com.gh4a.utils.RxUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import io.reactivex.Single;
import io.reactivex.disposables.CompositeDisposable;

public class BookmarkListFragment extends LoadingListFragmentBase implements
        LoaderManager.LoaderCallbacks<Cursor>, BookmarkAdapter.OnItemInteractListener {

    private ItemTouchHelper mItemTouchHelper;
    private final CompositeDisposable mDisposables = new CompositeDisposable();

    private final ActivityResultLauncher<String> mExportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"),
            uri -> {
                if (uri != null) {
                    exportBookmarks(uri);
                }
            });

    private final ActivityResultLauncher<String[]> mImportLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    importBookmarks(uri);
                }
            });

    public static BookmarkListFragment newInstance() {
        return new BookmarkListFragment();
    }

    private BookmarkAdapter mAdapter;

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setContentShown(false);
        LoaderManager.getInstance(this).initLoader(0, null, this);

        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                menuInflater.inflate(R.menu.bookmarks_menu, menu);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                int id = menuItem.getItemId();
                if (id == R.id.export_bookmarks) {
                    mExportLauncher.launch("octodroid-bookmarks.json");
                    return true;
                } else if (id == R.id.import_bookmarks) {
                    mImportLauncher.launch(new String[] { "application/json", "text/plain", "*/*" });
                    return true;
                }
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    @Override
    public void onDestroyView() {
        mDisposables.clear();
        super.onDestroyView();
    }

    private void exportBookmarks(@NonNull Uri targetUri) {
        Context appContext = requireContext().getApplicationContext();
        mDisposables.add(Single.fromCallable(() -> {
            JSONArray array = new JSONArray();
            try (Cursor cursor = appContext.getContentResolver().query(
                    BookmarksProvider.Columns.CONTENT_URI,
                    null, null, null, BookmarksProvider.Columns.ORDER_ID + " ASC")) {
                if (cursor != null) {
                    int nameIdx = cursor.getColumnIndexOrThrow(BookmarksProvider.Columns.NAME);
                    int typeIdx = cursor.getColumnIndexOrThrow(BookmarksProvider.Columns.TYPE);
                    int uriIdx = cursor.getColumnIndexOrThrow(BookmarksProvider.Columns.URI);
                    int extraIdx = cursor.getColumnIndexOrThrow(BookmarksProvider.Columns.EXTRA);
                    while (cursor.moveToNext()) {
                        JSONObject item = new JSONObject();
                        item.put("name", cursor.getString(nameIdx));
                        item.put("type", cursor.getInt(typeIdx));
                        item.put("uri", cursor.getString(uriIdx));
                        String extra = cursor.getString(extraIdx);
                        if (extra != null) {
                            item.put("extra", extra);
                        }
                        array.put(item);
                    }
                }
            }
            try (OutputStream out = appContext.getContentResolver().openOutputStream(targetUri)) {
                if (out == null) {
                    throw new IllegalStateException("Could not open output stream");
                }
                out.write(array.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            return array.length();
        }).compose(RxUtils::doInBackground).subscribe(
                count -> Toast.makeText(appContext,
                        appContext.getString(R.string.bookmarks_exported, count), Toast.LENGTH_SHORT).show(),
                e -> Toast.makeText(appContext,
                        R.string.bookmarks_export_failed, Toast.LENGTH_LONG).show()));
    }

    private void importBookmarks(@NonNull Uri sourceUri) {
        Context appContext = requireContext().getApplicationContext();
        mDisposables.add(Single.fromCallable(() -> {
            String json;
            try (InputStream in = appContext.getContentResolver().openInputStream(sourceUri);
                 ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                if (in == null) {
                    throw new IllegalStateException("Could not open input stream");
                }
                byte[] chunk = new byte[4096];
                int read;
                while ((read = in.read(chunk)) != -1) {
                    buffer.write(chunk, 0, read);
                }
                json = buffer.toString(StandardCharsets.UTF_8.name());
            }
            JSONArray array = new JSONArray(json);
            int imported = 0;
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                String name = item.optString("name", "");
                int type = item.optInt("type", BookmarksProvider.Columns.TYPE_REPO);
                String url = item.optString("uri", "");
                String extra = item.has("extra") && !item.isNull("extra")
                        ? item.getString("extra") : null;
                if (name.isEmpty() || url.isEmpty()) {
                    continue;
                }
                if (!BookmarksProvider.hasBookmarked(appContext, url)) {
                    if (BookmarksProvider.saveBookmarkInternal(appContext, name, type, url, extra)) {
                        imported++;
                    }
                }
            }
            return imported;
        }).compose(RxUtils::doInBackground).subscribe(
                count -> Toast.makeText(appContext,
                        appContext.getString(R.string.bookmarks_imported, count), Toast.LENGTH_SHORT).show(),
                e -> Toast.makeText(appContext,
                        R.string.bookmarks_import_failed, Toast.LENGTH_LONG).show()));
    }

    @Override
    protected void onRecyclerViewInflated(final RecyclerView view, LayoutInflater inflater) {
        super.onRecyclerViewInflated(view, inflater);
        mAdapter = new BookmarkAdapter(getActivity(), this);
        view.setAdapter(mAdapter);

        BookmarkDragHelperCallback callback =
                new BookmarkDragHelperCallback(getBaseActivity(), mAdapter);
        mItemTouchHelper = new ItemTouchHelper(callback);
        mItemTouchHelper.attachToRecyclerView(view);

        updateEmptyState();
    }

    @Override
    public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        return new CursorLoader(getActivity(), BookmarksProvider.Columns.CONTENT_URI,
                null, null, null, BookmarksProvider.Columns.ORDER_ID + " ASC");
    }

    @Override
    public void onLoadFinished(Loader<Cursor> loader, Cursor data) {
        mAdapter.swapCursor(data);
        setContentShown(true);
        updateEmptyState();
    }

    @Override
    public void onStop() {
        if (mAdapter != null) {
            mAdapter.updateOrder(getActivity());
        }
        super.onStop();
    }

    @Override
    public void onLoaderReset(Loader<Cursor> loader) {
        mAdapter.swapCursor(null);
        updateEmptyState();
    }

    @Override
    public void onRefresh() {
        setContentShown(false);
        Loader loader = LoaderManager.getInstance(this).getLoader(0);
        if (loader != null) {
            loader.onContentChanged();
        }
    }

    @Override
    protected int getEmptyTextResId() {
        return R.string.no_bookmarks;
    }

    @Override
    public void onItemClick(long id, String url) {
        startActivity(BrowseFilter.makeRedirectionIntent(getActivity(), Uri.parse(url), null));
    }

    @Override
    public void onItemDrag(RecyclerView.ViewHolder viewHolder) {
        mItemTouchHelper.startDrag(viewHolder);
    }

    public static class BookmarkDragHelperCallback extends ItemTouchHelper.SimpleCallback {
        private final BaseActivity mBaseActivity;
        private final BookmarkAdapter mAdapter;

        public BookmarkDragHelperCallback(BaseActivity baseActivity, BookmarkAdapter adapter) {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN,
                  // disable left swipe to avoid accidentally removing a bookmark when
                  // moving to the Stars tab in the "Bookmarks and Stars" screen
                  ItemTouchHelper.RIGHT);
            mBaseActivity = baseActivity;
            mAdapter = adapter;
        }

        @Override
        public boolean onMove(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder,
                RecyclerView.ViewHolder target) {
            int fromPos = viewHolder.getBindingAdapterPosition();
            int toPos = target.getBindingAdapterPosition();

            mAdapter.onItemMoved(fromPos, toPos);
            return false;
        }

        @Override
        public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
            mAdapter.onItemSwiped(viewHolder);
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
            super.onSelectedChanged(viewHolder, actionState);

            boolean isDragging = actionState == ItemTouchHelper.ACTION_STATE_DRAG;
            mBaseActivity.setCanSwipeToRefresh(!isDragging);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return false;
        }
    }
}
