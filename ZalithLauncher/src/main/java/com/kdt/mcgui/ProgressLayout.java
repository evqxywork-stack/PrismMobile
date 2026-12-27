package com.kdt.mcgui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import com.movtery.zalithlauncher.ui.dotcraft.PrismTaskPanel;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native launcher status bar, refreshed from the live global task registry. */
public class ProgressLayout extends LinearLayout implements View.OnClickListener, TaskCountListener {
    public static final String UNPACK_RUNTIME="unpack_runtime";
    public static final String DOWNLOAD_MINECRAFT="download_minecraft";
    public static final String DOWNLOAD_VERSION_LIST="download_verlist";
    public static final String LOGIN_ACCOUNT="login_account";
    public static final String INSTALL_RESOURCE="install_resource";
    public static final String CHECKING_MODS="checking_mods";

    private final Handler uiHandler=new Handler(Looper.getMainLooper());
    private final AtomicBoolean scheduled=new AtomicBoolean();
    private PrismTaskPanel panel;
    private volatile boolean listening;
    private final Runnable render=()->{
        scheduled.set(false);
        if(!listening)return;
        java.util.List<ProgressKeeper.TaskSnapshot> tasks=ProgressKeeper.snapshot();
        panel.render(tasks);setVisibility(tasks.isEmpty()?GONE:VISIBLE);
    };
    private final Runnable change=this::queueRender;

    public ProgressLayout(@NonNull Context c){super(c);init();}
    public ProgressLayout(@NonNull Context c,@Nullable AttributeSet a){super(c,a);init();}
    public ProgressLayout(@NonNull Context c,@Nullable AttributeSet a,int d){super(c,a,d);init();}
    public ProgressLayout(@NonNull Context c,@Nullable AttributeSet a,int d,int r){super(c,a,d,r);init();}
    private void init(){
        setOrientation(VERTICAL);
        panel=new PrismTaskPanel(getContext());
        addView(panel,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        setVisibility(GONE);
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        listening=true;ProgressKeeper.addChangeListener(change);queueRender();
    }
    @Override protected void onDetachedFromWindow(){cleanUpObservers();super.onDetachedFromWindow();}
    private void queueRender(){
        // Coalesce per-file byte updates; the status registry itself always receives every update.
        if(listening&&scheduled.compareAndSet(false,true))uiHandler.postDelayed(render,60L);
    }
    // Older callers may announce specific task keys. The live registry already covers all of them.
    public void observe(String progressKey){queueRender();}
    public void unObserve(String progressKey){queueRender();}
    public void cleanUpObservers(){
        listening=false;ProgressKeeper.removeChangeListener(change);uiHandler.removeCallbacks(render);scheduled.set(false);
    }
    public boolean hasProcesses(){return ProgressKeeper.getTaskCount()>0;}
    public static void setProgress(String key,int progress,@StringRes int resource,Object... message){
        ProgressKeeper.submitProgress(key,progress,resource,message);
    }
    public static void clearProgress(String key){setProgress(key,-1,-1);}
    @Override public void onClick(View v){panel.toggle();}
    @Override public void onUpdateTaskCount(int tc){queueRender();}
}
