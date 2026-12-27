package com.movtery.zalithlauncher.ui.subassembly.customcontrols;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.movtery.zalithlauncher.R;
import com.movtery.zalithlauncher.databinding.ItemControlListViewBinding;
import com.movtery.zalithlauncher.setting.AllSettings;
import com.movtery.zalithlauncher.ui.dotcraft.PrismAppearance;
import com.movtery.zalithlauncher.task.Task;
import com.movtery.zalithlauncher.task.TaskExecutors;
import com.movtery.zalithlauncher.ui.dialog.ControlInfoDialog;
import com.movtery.zalithlauncher.utils.path.PathManager;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Compact Prism-style list, shared by the launcher and the in-game control picker. */
public class ControlListAdapter extends RecyclerView.Adapter<ControlListAdapter.Holder> {
    private final List<ControlItemBean> data = new ArrayList<>();
    private OnItemClickListener listener;
    private Runnable refreshListener;
    private String selected;
    private boolean managerMode;
    public void setManagerMode(boolean value) { managerMode = value; }
    @SuppressLint("NotifyDataSetChanged")
    public void setSelection(String name) {
        selected=name;
        notifyDataSetChanged();
    }
    public ControlItemBean getItem(String name) {
        if (name == null) return null;
        for (ControlItemBean item : data) if (name.equals(item.controlInfoData.fileName)) return item;
        return null;
    }
    public String firstValidName() {
        for (ControlItemBean item : data) if (!item.isInvalid) return item.controlInfoData.fileName;
        return null;
    }
    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(ItemControlListViewBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }
    @Override public int getItemCount() { return data.size(); }
    @SuppressLint("NotifyDataSetChanged")
    public void updateItems(List<ControlItemBean> items) {
        data.clear(); data.addAll(items); notifyDataSetChanged();
    }
    public void setOnItemClickListener(OnItemClickListener value) { listener=value; }
    public void setOnInfoChangedListener(Runnable value) { refreshListener=value; }
    public interface OnItemClickListener {
        void onItemClick(String name);
        void onLongClick(String name);
        void onInvalidItemClick(String name);
    }
    private static boolean present(String value) { return value!=null&&!value.isEmpty()&&!"null".equals(value); }
    private static String displayName(Context context, ControlInfoData item) {
        if ("control.default.title.text".equals(item.name)) return context.getString(R.string.controls_info_default_title);
        return present(item.name) ? item.name : item.fileName;
    }
    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        final ControlItemBean item=data.get(position);
        final ControlInfoData info=item.controlInfoData;
        final Context context=holder.itemView.getContext();
        final String name=info.fileName;
        final boolean selectedRow=name!=null&&name.equals(selected);
        final boolean isDefault=!item.isInvalid&&new File(PathManager.DIR_CTRLMAP_PATH,name).getAbsolutePath()
                .equals(new File(AllSettings.getDefaultCtrl().getValue()).getAbsolutePath());
        final boolean modern=PrismAppearance.isModern(context);
        int bg=modern?(selectedRow?Color.rgb(36,67,86):Color.rgb(38,43,50)):
                (selectedRow?Color.rgb(33,66,85):(position%2==0?Color.rgb(22,25,27):Color.rgb(28,31,34)));
        GradientDrawable surface=new GradientDrawable();
        surface.setColor(bg);
        if(modern)surface.setCornerRadius(context.getResources().getDisplayMetrics().density*12);
        if(selectedRow)surface.setStroke(Math.max(1,Math.round(context.getResources().getDisplayMetrics().density)),Color.rgb(61,174,233));
        holder.itemView.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF),surface,null));
        holder.itemView.setSelected(selectedRow);
        holder.binding.title.setText(item.isInvalid?name:displayName(context,info));
        holder.binding.title.setTextColor(item.isInvalid?Color.rgb(251,139,139):Color.rgb(242,242,242));
        String secondary=name;
        if(!item.isInvalid&&present(info.author))secondary+=" · "+info.author;
        if(!item.isInvalid&&present(info.version))secondary+=" · "+info.version;
        holder.binding.desc.setText(secondary);
        holder.binding.image.setImageResource(item.isInvalid?R.drawable.dc_prism_status_bad:R.drawable.dc_prism_instance_settings);
        holder.binding.status.setVisibility(isDefault||item.isInvalid?View.VISIBLE:View.GONE);
        String status=item.isInvalid?context.getString(R.string.controls_info_invalid):context.getString(R.string.prism_controls_default);
        holder.binding.status.setText(status);
        holder.binding.status.setTextColor(item.isInvalid?Color.rgb(251,139,139):Color.rgb(100,215,138));
        holder.itemView.setContentDescription((item.isInvalid?name:displayName(context,info))+((isDefault||item.isInvalid)?" · "+status:""));
        holder.binding.infoButton.setVisibility(managerMode||item.isInvalid?View.GONE:View.VISIBLE);
        holder.binding.infoButton.setOnClickListener(v -> {
            ControlInfoDialog dialog=new ControlInfoDialog(context,info,Task.runTask(TaskExecutors.getAndroidUI(),()->{
                if(refreshListener!=null)refreshListener.run();
                return null;
            }));
            dialog.show();
        });
        holder.itemView.setOnClickListener(v -> {
            if(listener==null)return;
            if(item.isInvalid)listener.onInvalidItemClick(name); else listener.onItemClick(name);
        });
        holder.itemView.setOnLongClickListener(v -> {
            if(listener==null||item.isInvalid)return false;
            listener.onLongClick(name);return true;
        });
    }
    static final class Holder extends RecyclerView.ViewHolder {
        final ItemControlListViewBinding binding;
        Holder(ItemControlListViewBinding b) {
            super(b.getRoot()); binding=b;
            Context context=itemView.getContext();
            if(PrismAppearance.isModern(context)){
                float d=context.getResources().getDisplayMetrics().density;
                itemView.setMinimumHeight(Math.round(72*d));
                itemView.setPadding(Math.round(12*d),Math.round(9*d),Math.round(10*d),Math.round(9*d));
                android.view.ViewGroup.LayoutParams lp=itemView.getLayoutParams();
                if(lp instanceof RecyclerView.LayoutParams){
                    ((RecyclerView.LayoutParams)lp).setMargins(Math.round(5*d),Math.round(4*d),Math.round(5*d),Math.round(4*d));
                }
                android.view.ViewGroup.LayoutParams image=b.image.getLayoutParams();
                image.width=image.height=Math.round(36*d);b.image.setLayoutParams(image);
                android.view.ViewGroup.LayoutParams info=b.infoButton.getLayoutParams();
                info.width=info.height=Math.round(48*d);b.infoButton.setLayoutParams(info);
                b.title.setTextSize(15);
            }
            try {
                Typeface normal=Typeface.createFromAsset(itemView.getContext().getAssets(),"dotcraft-fonts/NotoSans-Regular.ttf");
                b.title.setTypeface(normal,Typeface.BOLD); b.desc.setTypeface(normal); b.status.setTypeface(normal);
            } catch(RuntimeException ignored) {}
        }
    }
}
