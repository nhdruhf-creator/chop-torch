package cn.chop.torch;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Control-center (quick settings) tile: toggles the chop gesture
 * listener, same switch as the home page pill.
 */
public class ChopTileService extends TileService {

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        getSharedPreferences("chop", MODE_PRIVATE)
                .edit().putBoolean("wizardTile", true).apply();
    }

    @Override
    public void onTileRemoved() {
        super.onTileRemoved();
        getSharedPreferences("chop", MODE_PRIVATE)
                .edit().putBoolean("wizardTile", false).apply();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        refreshTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        SharedPreferences prefs = getSharedPreferences("chop", MODE_PRIVATE);
        boolean enabled = !prefs.getBoolean("enabled", false);
        prefs.edit().putBoolean("enabled", enabled).apply();
        if (enabled) {
            ChopService.start(this);
        } else {
            ChopService.stop(this);
        }
        refreshTile();
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean enabled = getSharedPreferences("chop", MODE_PRIVATE)
                .getBoolean("enabled", false);
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("切切开手电");
        tile.setSubtitle(enabled ? "已开启" : "已关闭");
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_tile));
        tile.updateTile();
    }

    /** Ask the system to refresh the tile after the switch changes elsewhere. */
    public static void requestRefresh(Context context) {
        try {
            TileService.requestListeningState(context,
                    new ComponentName(context, ChopTileService.class));
        } catch (Exception ignored) {}
    }
}
