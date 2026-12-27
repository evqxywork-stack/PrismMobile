package net.kdt.pojavlaunch.customcontrols.gamepad;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.movtery.zalithlauncher.R;
import com.movtery.zalithlauncher.ui.dialog.KeyboardDialog;

import net.kdt.pojavlaunch.EfficientAndroidLWJGLKeycode;
import net.kdt.pojavlaunch.GrabListener;
import net.kdt.pojavlaunch.Tools;

public class GamepadMapperAdapter extends RecyclerView.Adapter<GamepadMapperAdapter.ViewHolder> implements GamepadDataProvider {
    private static final int BUTTON_COUNT = 20;

    private final KeyboardDialog keyboardDialog;
    private GamepadMap mSimulatedGamepadMap;
    private RebinderButton[] mRebinderButtons;
    private GamepadEmulatedButton[] mRealButtons;
    private final ArrayAdapter<String> mKeyAdapter;
    private final int mSpecialKeycodeCount;
    private GrabListener mGamepadGrabListener;
    private boolean mGrabState = false;
    private boolean mOldState = false;

    private final InstanceGamepadProfile mDraft;
    public GamepadMapperAdapter(Context context) { this(context, null); }

    public GamepadMapperAdapter(Context context, InstanceGamepadProfile draft) {
        mDraft = draft;
        if (draft == null) GamepadMapStore.load();
        mKeyAdapter = new ArrayAdapter<>(context, R.layout.item_centered_textview_large);
        String[] specialKeycodeNames = GamepadMap.getSpecialKeycodeNames(context);
        mSpecialKeycodeCount = specialKeycodeNames.length;
        mKeyAdapter.addAll(specialKeycodeNames);
        mKeyAdapter.addAll(EfficientAndroidLWJGLKeycode.generateKeyName());
        createRebinderMap();
        updateRealButtons();

        keyboardDialog = new KeyboardDialog(context, true);
    }

    private void createRebinderMap() {
        mRebinderButtons = new RebinderButton[BUTTON_COUNT];
        mRealButtons = new GamepadEmulatedButton[BUTTON_COUNT];
        mSimulatedGamepadMap = new GamepadMap();
        int index = 0;
        mSimulatedGamepadMap.BUTTON_A = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_a, R.string.controller_button_a);
        mSimulatedGamepadMap.BUTTON_B = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_b, R.string.controller_button_b);
        mSimulatedGamepadMap.BUTTON_X = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_x, R.string.controller_button_x);
        mSimulatedGamepadMap.BUTTON_Y = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_y, R.string.controller_button_y);
        mSimulatedGamepadMap.BUTTON_START = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_start, R.string.controller_button_start);
        mSimulatedGamepadMap.BUTTON_SELECT = mRebinderButtons[index++] = new RebinderButton(R.drawable.button_select, R.string.generic_select);
        mSimulatedGamepadMap.TRIGGER_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.trigger_right, R.string.controller_button_trigger_right);
        mSimulatedGamepadMap.TRIGGER_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.trigger_left, R.string.controller_button_trigger_left);
        mSimulatedGamepadMap.SHOULDER_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.shoulder_right, R.string.controller_button_shoulder_right);
        mSimulatedGamepadMap.SHOULDER_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.shoulder_left, R.string.controller_button_shoulder_left);
        mSimulatedGamepadMap.DIRECTION_FORWARD = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_forward);
        mSimulatedGamepadMap.DIRECTION_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_right);
        mSimulatedGamepadMap.DIRECTION_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_left);
        mSimulatedGamepadMap.DIRECTION_BACKWARD = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right, R.string.controller_direction_backward);
        mSimulatedGamepadMap.THUMBSTICK_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_right_click, R.string.controller_stick_press_r);
        mSimulatedGamepadMap.THUMBSTICK_LEFT = mRebinderButtons[index++] = new RebinderButton(R.drawable.stick_left_click, R.string.controller_stick_press_l);
        mSimulatedGamepadMap.DPAD_UP = mRebinderButtons[index++] = new RebinderButton(R.drawable.dpad_up, R.string.controller_dpad_up);
        mSimulatedGamepadMap.DPAD_DOWN = mRebinderButtons[index++] = new RebinderButton(R.drawable.dpad_down, R.string.controller_dpad_down);
        mSimulatedGamepadMap.DPAD_RIGHT = mRebinderButtons[index++] = new RebinderButton(R.drawable.dpad_right, R.string.controller_dpad_right);
        mSimulatedGamepadMap.DPAD_LEFT = mRebinderButtons[index] = new RebinderButton(R.drawable.dpad_left, R.string.controller_dpad_left);
    }

    private void updateRealButtons() {
        GamepadMap currentRealMap = mDraft == null
                ? (mGrabState ? GamepadMapStore.getGameMap() : GamepadMapStore.getMenuMap())
                : (mGrabState ? mDraft.getGameMap() : mDraft.getMenuMap());
        int index = 0;
        mRealButtons[index++] = currentRealMap.BUTTON_A;
        mRealButtons[index++] = currentRealMap.BUTTON_B;
        mRealButtons[index++] = currentRealMap.BUTTON_X;
        mRealButtons[index++] = currentRealMap.BUTTON_Y;
        mRealButtons[index++] = currentRealMap.BUTTON_START;
        mRealButtons[index++] = currentRealMap.BUTTON_SELECT;
        mRealButtons[index++] = currentRealMap.TRIGGER_RIGHT;
        mRealButtons[index++] = currentRealMap.TRIGGER_LEFT;
        mRealButtons[index++] = currentRealMap.SHOULDER_RIGHT;
        mRealButtons[index++] = currentRealMap.SHOULDER_LEFT;
        mRealButtons[index++] = currentRealMap.DIRECTION_FORWARD;
        mRealButtons[index++] = currentRealMap.DIRECTION_RIGHT;
        mRealButtons[index++] = currentRealMap.DIRECTION_LEFT;
        mRealButtons[index++] = currentRealMap.DIRECTION_BACKWARD;
        mRealButtons[index++] = currentRealMap.THUMBSTICK_RIGHT;
        mRealButtons[index++] = currentRealMap.THUMBSTICK_LEFT;
        mRealButtons[index++] = currentRealMap.DPAD_UP;
        mRealButtons[index++] = currentRealMap.DPAD_DOWN;
        mRealButtons[index++] = currentRealMap.DPAD_RIGHT;
        mRealButtons[index] = currentRealMap.DPAD_LEFT;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());
        View view = layoutInflater.inflate(R.layout.item_controller_mapping, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.attach(position);
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        super.onViewRecycled(holder);
        holder.detach();
    }

    @Override
    public int getItemCount() {
        return mRebinderButtons.length;
    }

    private void updateStickIcons() {
        // Which stick is used for keyboard emulation depends on grab state, so we need
        // to update the mapper UI icons accordingly
        int stickIcon = mGrabState ? R.drawable.stick_left : R.drawable.stick_right;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_FORWARD).iconResourceId = stickIcon;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_BACKWARD).iconResourceId = stickIcon;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_RIGHT).iconResourceId = stickIcon;
        ((RebinderButton)mSimulatedGamepadMap.DIRECTION_LEFT).iconResourceId = stickIcon;
    }

    private static class RebinderButton extends GamepadButton {
        public int iconResourceId;
        public final int localeResourceId;
        private ViewHolder mButtonHolder;

        public RebinderButton(int iconResourceId, int localeResourceId) {
            this.iconResourceId = iconResourceId;
            this.localeResourceId = localeResourceId;
        }

        public void changeViewHolder(ViewHolder viewHolder) {
            mButtonHolder = viewHolder;
            if(mButtonHolder != null) mButtonHolder.setPressed(mIsDown);
        }
        
        @Override
        protected void onDownStateChanged(boolean isDown) {
            if(mButtonHolder == null) return;
            mButtonHolder.setPressed(isDown);
        }
    }

    public class ViewHolder extends RecyclerView.ViewHolder implements AdapterView.OnItemSelectedListener, View.OnClickListener, CompoundButton.OnCheckedChangeListener {
        private static final int COLOR_ACTIVE_BUTTON = 0xFF214255;
        private final Context mContext;
        private final ImageView mButtonIcon;
        private final ImageView mExpansionIndicator;
        private final Spinner[] mKeySpinners;
        private final View mExpandedView;
        private final SwitchCompat mToggleableSwitch;
        private final TextView mKeycodeLabel;
        private int mAttachedPosition = -1;
        private GamepadEmulatedButton mAttachedButton;
        private short[] mKeycodes;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            mContext = itemView.getContext();
            mButtonIcon = itemView.findViewById(R.id.controller_mapper_button);
            mExpandedView = itemView.findViewById(R.id.controller_mapper_expanded_view);
            mExpansionIndicator = itemView.findViewById(R.id.controller_mapper_expand_button);
            mExpansionIndicator.setColorFilter(0xFFAAB0B6);
            mKeycodeLabel = itemView.findViewById(R.id.controller_mapper_keycode_label);
            mToggleableSwitch = itemView.findViewById(R.id.controller_mapper_toggleable_switch);
            mToggleableSwitch.setOnCheckedChangeListener(this);
            View defaultView = itemView.findViewById(R.id.controller_mapper_default_view);
            defaultView.setOnClickListener(this);
            mKeySpinners = new Spinner[4];
            mKeySpinners[0] = itemView.findViewById(R.id.controller_mapper_key_spinner1);
            mKeySpinners[1] = itemView.findViewById(R.id.controller_mapper_key_spinner2);
            mKeySpinners[2] = itemView.findViewById(R.id.controller_mapper_key_spinner3);
            mKeySpinners[3] = itemView.findViewById(R.id.controller_mapper_key_spinner4);
            View[] mKeyClickViews = new View[4];
            mKeyClickViews[0] = itemView.findViewById(R.id.controller_mapper_key_view1);
            mKeyClickViews[1] = itemView.findViewById(R.id.controller_mapper_key_view2);
            mKeyClickViews[2] = itemView.findViewById(R.id.controller_mapper_key_view3);
            mKeyClickViews[3] = itemView.findViewById(R.id.controller_mapper_key_view4);
            for (int i = 0; i < mKeySpinners.length; i++) {
                mKeySpinners[i].setAdapter(mKeyAdapter);
                int finalI = i;
                mKeyClickViews[i].setOnClickListener(v -> keyboardDialog.setOnKeycodeSelectListener(mKeySpinners[finalI]::setSelection).show());
                mKeySpinners[i].setOnItemSelectedListener(this);
            }
        }
        private void attach(int index) {
            if (mAttachedPosition >= 0) detach();
            RebinderButton rebinderButton = mRebinderButtons[index];
            mExpandedView.setVisibility(View.GONE);
            mButtonIcon.setImageResource(rebinderButton.iconResourceId);
            String buttonName = mContext.getString(rebinderButton.localeResourceId);
            mButtonIcon.setContentDescription(buttonName);
            rebinderButton.changeViewHolder(this);

            GamepadEmulatedButton realButton = mRealButtons[index];

            mAttachedButton = realButton;
            if(realButton instanceof GamepadButton) {
                mToggleableSwitch.setChecked(((GamepadButton)realButton).isToggleable);
                mToggleableSwitch.setVisibility(View.VISIBLE);
            }else {
                mToggleableSwitch.setVisibility(View.GONE);
            }

            mKeycodes = realButton.keycodes;

            int spinnerIndex;

            // Populate spinners with known keycodes until we run out of keycodes
            for(spinnerIndex = 0; spinnerIndex < mKeycodes.length; spinnerIndex++) {
                Spinner keySpinner = mKeySpinners[spinnerIndex];
                keySpinner.setEnabled(true);
                short keyCode = mKeycodes[spinnerIndex];
                int selected;
                if(keyCode < 0) selected = keyCode + mSpecialKeycodeCount;
                else selected = EfficientAndroidLWJGLKeycode.getIndexByValue(keyCode) + mSpecialKeycodeCount;
                keySpinner.setSelection(selected);
            }
            // In case if there is too much spinners, disable the rest of them
            for(;spinnerIndex < mKeySpinners.length; spinnerIndex++) {
                mKeySpinners[spinnerIndex].setEnabled(false);
            }
            updateKeycodeLabel();
            updateIndicator(mExpandedView.getVisibility() != View.VISIBLE);

            mAttachedPosition = index;
        }
        private void detach() {
            if (mAttachedPosition >= 0) mRebinderButtons[mAttachedPosition].changeViewHolder(null);
            mAttachedPosition = -1;
            mAttachedButton = null;
        }
        private void setPressed(boolean pressed) {
            itemView.setBackgroundColor(pressed ? COLOR_ACTIVE_BUTTON : Color.TRANSPARENT);
        }

        private void updateKeycodeLabel() {
            if (mKeycodes == null) return;
            StringBuilder labelBuilder = new StringBuilder();
            int unspecifiedPosition = GamepadMap.UNSPECIFIED + mSpecialKeycodeCount;
            for (short code : mKeycodes) {
                if (code == GamepadMap.UNSPECIFIED) continue;
                if (labelBuilder.length() != 0) labelBuilder.append(" + ");
                int index = code < 0 ? code + mSpecialKeycodeCount
                        : EfficientAndroidLWJGLKeycode.getIndexByValue(code) + mSpecialKeycodeCount;
                if (index >= 0 && index < mKeyAdapter.getCount()) labelBuilder.append(mKeyAdapter.getItem(index));
            }
            if (labelBuilder.length() == 0) labelBuilder.append(mKeyAdapter.getItem(unspecifiedPosition));
            CharSequence buttonName = mButtonIcon.getContentDescription();
            mKeycodeLabel.setText(buttonName + "  •  " + labelBuilder);
        }

        private void updateIndicator(boolean rotation) {
            mExpansionIndicator.setRotation(rotation ? 180 : 0);
        }

        @Override
        public void onItemSelected(AdapterView<?> adapterView, View view, int selectionIndex, long selectionId) {
            if(mAttachedPosition == -1) return;
            int editedKeycodeIndex = -1;
            for(int i = 0; i < mKeySpinners.length && i < mKeycodes.length; i++) {
                if(!adapterView.equals(mKeySpinners[i])) continue;
                editedKeycodeIndex = i;
                break;
            }
            if(editedKeycodeIndex == -1) return;
            short current = mKeycodes[editedKeycodeIndex];
            int currentSelection = current < 0 ? current + mSpecialKeycodeCount
                    : EfficientAndroidLWJGLKeycode.getIndexByValue(current) + mSpecialKeycodeCount;
            // RecyclerView binding can invoke the spinner listener. Do not rewrite an unchanged
            // key (including keys not present in the picker) just by opening the editor.
            if (selectionIndex == currentSelection || selectionIndex < 0 || selectionIndex >= mKeyAdapter.getCount()) return;
            int keycode_offset = selectionIndex - mSpecialKeycodeCount;
            if(selectionIndex < mSpecialKeycodeCount) mKeycodes[editedKeycodeIndex] = (short) (keycode_offset);
            else mKeycodes[editedKeycodeIndex] = EfficientAndroidLWJGLKeycode.getValueByIndex(keycode_offset);
            updateKeycodeLabel();
            try {
                if (mDraft == null) GamepadMapStore.save();
            }catch (Exception e) {
                Tools.showError(adapterView.getContext(), e);
            }
        }

        @Override
        public void onNothingSelected(AdapterView<?> adapterView) {

        }

        @Override
        public void onClick(View view) {
            int visibility = mExpandedView.getVisibility();
            switch (visibility) {
                case View.INVISIBLE:
                case View.GONE:
                    updateIndicator(false);
                    mExpandedView.setVisibility(View.VISIBLE);
                    break;
                case View.VISIBLE:
                    updateIndicator(true);
                    mExpandedView.setVisibility(View.GONE);
            }
        }

        @Override
        public void onCheckedChanged(CompoundButton compoundButton, boolean checked) {
            if(mAttachedPosition < 0 || !(mAttachedButton instanceof GamepadButton)) return;
            ((GamepadButton)mAttachedButton).isToggleable = checked;
            try {
                if (mDraft == null) GamepadMapStore.save();
            }catch (Exception e) {
                Tools.showError(compoundButton.getContext(), e);
            }
        }
    }

    @Override
    public GamepadMap getMenuMap() {
        return mSimulatedGamepadMap;
    }

    @Override
    public GamepadMap getGameMap() {
        return mSimulatedGamepadMap;
    }

    @Override
    public boolean isGrabbing() {
        return mGrabState;
    }

    @Override
    public void attachGrabListener(GrabListener grabListener) {
        mGamepadGrabListener = grabListener;
        grabListener.onGrabState(mGrabState);
    }

    public void reloadRealMaps() {
        updateRealButtons();
        updateStickIcons();
        notifyItemRangeChanged(0, mRebinderButtons.length);
    }

    public void setGrabState(boolean newState) {
        mGrabState = newState;
        if(mGamepadGrabListener != null) mGamepadGrabListener.onGrabState(newState);
        if(mGrabState == mOldState) return;
        updateRealButtons();
        updateStickIcons();
        notifyItemRangeChanged(0, mRebinderButtons.length);
        mOldState = mGrabState;
    }
}
