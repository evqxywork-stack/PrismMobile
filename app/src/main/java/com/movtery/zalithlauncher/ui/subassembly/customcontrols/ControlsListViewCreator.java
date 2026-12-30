package com.movtery.zalithlauncher.ui.subassembly.customcontrols;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.animation.LayoutAnimationController;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.movtery.zalithlauncher.R;
import com.movtery.zalithlauncher.task.Task;
import com.movtery.zalithlauncher.task.TaskExecutors;
import com.movtery.zalithlauncher.ui.dialog.DeleteDialog;
import com.movtery.zalithlauncher.ui.subassembly.filelist.RefreshListener;
import com.movtery.zalithlauncher.utils.path.PathManager;
import com.movtery.zalithlauncher.utils.file.FileTools;
import com.movtery.zalithlauncher.utils.stringutils.StringFilter;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class ControlsListViewCreator {
    private final Context context;
    private final RecyclerView mainListView;
    private final AtomicInteger searchCount = new AtomicInteger(0);

    private ControlListAdapter controlListAdapter;
    private ControlSelectedListener selectedListener;
    private RefreshListener refreshListener;
    private File fullPath = new File(PathManager.DIR_CTRLMAP_PATH);
    private String filterString = "";
    private boolean showSearchResultsOnly = false;
    private boolean caseSensitive = false;
    private TextView searchCountText;
    private long refreshGeneration;

    public ControlsListViewCreator(Context context, RecyclerView recyclerView) {
        this.context = context;
        this.mainListView = recyclerView;
        init();
    }

    public void init() {
        controlListAdapter = new ControlListAdapter();
        controlListAdapter.setOnItemClickListener(new ControlListAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(String name) {
                File file = new File(fullPath, name);
                if (selectedListener != null) selectedListener.onItemSelected(file);
            }

            @Override
            public void onLongClick(String name) {
                File file = new File(fullPath, name);
                if (selectedListener != null) selectedListener.onItemLongClick(file);
            }

            @Override
            public void onInvalidItemClick(String name) {
                File file = new File(fullPath, name);
                List<File> files = new ArrayList<>();
                files.add(file);
                new DeleteDialog(
                        context,
                        Task.runTask(TaskExecutors.getAndroidUI(), () -> {
                            refresh();
                            return null;
                        }),
                        files
                ).show();
            }
        });

        RecyclerView.LayoutManager layoutManager = new LinearLayoutManager(context);
        mainListView.setLayoutManager(layoutManager);
        controlListAdapter.setOnInfoChangedListener(this::refresh);
        mainListView.setAdapter(controlListAdapter);
    }

    public void setSelectedListener(ControlSelectedListener listener) {
        this.selectedListener = listener;
    }

    public void setRefreshListener(RefreshListener listener) {
        this.refreshListener = listener;
    }

    public void setShowSearchResultsOnly(boolean showSearchResultsOnly) {
        this.showSearchResultsOnly = showSearchResultsOnly;
    }

    public int getItemCount() {
        return controlListAdapter.getItemCount();
    }

    public void setManagerMode(boolean value) { controlListAdapter.setManagerMode(value); }
    public void setSelection(String name) { controlListAdapter.setSelection(name); }
    public ControlItemBean getItem(String name) { return controlListAdapter.getItem(name); }
    public String firstValidName() { return controlListAdapter.firstValidName(); }

    private List<ControlItemBean> loadInfoData(File path, String query, boolean sensitive, boolean onlyResults) {
        List<ControlItemBean> data = new ArrayList<>();

        File[] files = path.listFiles();
        if (files != null) {
            java.util.Arrays.sort(files,java.util.Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
            for (File file : files) {
                if (file.isFile()) {
                    ControlInfoData controlInfoData = null;
                    if (file.getName().endsWith(".json")) { //只有.json文件会被尝试识别
                        controlInfoData = EditControlData.loadFormFile(context, file);
                    }

                    boolean matches = query == null || query.isEmpty() ||
                        StringFilter.containsSubstring(file.getName(), query, sensitive) ||
                        (controlInfoData != null && StringFilter.containsSubstring(controlInfoData.name, query, sensitive));
                    if (onlyResults && !matches) continue;
                    ControlItemBean controlItemBean;
                    if (controlInfoData == null) {
                        ControlInfoData invalidInfoData = new ControlInfoData();
                        invalidInfoData.fileName = file.getName();
                        controlItemBean = new ControlItemBean(invalidInfoData);
                        controlItemBean.isInvalid = true;
                    } else {
                        controlItemBean = new ControlItemBean(controlInfoData);
                        controlItemBean.isHighlighted = matches && query != null && !query.isEmpty();
                    }

                    data.add(controlItemBean);
                }
            }
        }

        return data;
    }

    public void listAtPath() {
        this.fullPath = controlPath();
        refresh();
    }

    public File getFullPath() {
        return this.fullPath;
    }

    public void searchControls(TextView searchCountText, String filterString, boolean caseSensitive) {
        searchCount.set(0);
        this.filterString = filterString;
        this.caseSensitive = caseSensitive;
        this.searchCountText = searchCountText;
        refresh();
    }

    private File controlPath() {
        File ctrlPath = new File(PathManager.DIR_CTRLMAP_PATH);
        if (!ctrlPath.exists()) FileTools.mkdirs(ctrlPath);
        return ctrlPath;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void refresh() {
        final long generation = ++refreshGeneration;
        final File path = fullPath;
        final String query = filterString;
        final boolean sensitive = caseSensitive;
        final boolean onlyResults = showSearchResultsOnly;
        Task.runTask(() -> loadInfoData(path, query, sensitive, onlyResults))
        .ended(TaskExecutors.getAndroidUI(), data -> {
            // Search text may change while a previous disk scan is still running.
            if (generation != refreshGeneration) return;
            controlListAdapter.updateItems(data);
            if (searchCountText != null) {
                int count = 0;
                for (ControlItemBean item : data) if (item.isHighlighted) count++;
                searchCountText.setText(searchCountText.getContext().getString(R.string.search_count, count));
                searchCountText.setVisibility(View.VISIBLE);
            }
            if (refreshListener != null) refreshListener.onRefresh();
        }).execute();
    }
}
