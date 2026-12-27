package net.kdt.pojavlaunch.customcontrols.gamepad;

import net.kdt.pojavlaunch.GrabListener;

import org.lwjgl.glfw.CallbackBridge;

public class DefaultDataProvider implements GamepadDataProvider {
    public static final DefaultDataProvider INSTANCE = new DefaultDataProvider();

    private final InstanceGamepadProfile profile;
    private DefaultDataProvider() { profile = null; }
    private DefaultDataProvider(InstanceGamepadProfile profile) { this.profile = profile; }

    /** Snapshot at launch, before controller input creates the Gamepad. */
    public static DefaultDataProvider forInstance(java.io.File versionDir) {
        return new DefaultDataProvider(InstanceGamepadProfile.edit(versionDir));
    }

    @Override
    public GamepadMap getGameMap() {
        return profile == null ? GamepadMapStore.getGameMap() : InstanceGamepadProfile.copy(profile.getGameMap());
    }


    @Override
    public GamepadMap getMenuMap() {
        return profile == null ? GamepadMapStore.getMenuMap() : InstanceGamepadProfile.copy(profile.getMenuMap());
    }

    @Override
    public boolean isGrabbing() {
        return CallbackBridge.isGrabbing();
    }

    @Override
    public void attachGrabListener(GrabListener grabListener) {
        CallbackBridge.addGrabListener(grabListener);
    }
}
