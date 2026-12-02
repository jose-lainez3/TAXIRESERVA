package com.taxisurfcity.agenda;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** User-initiated quick settings entry; never reads clipboard in the service. */
public final class QuickBookingTile extends TileService {
    @Override public void onStartListening(){super.onStartListening();Tile t=getQsTile();if(t!=null){t.setLabel("JARVIS · Agendar");t.setState(Tile.STATE_INACTIVE);t.updateTile();}}
    @Override public void onClick(){super.onClick();if(isLocked()){unlockAndRun(this::open);return;}open();}
    @SuppressWarnings("deprecation") private void open(){
        Intent i=new Intent(this,QuickClipboardActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if(Build.VERSION.SDK_INT>=34){PendingIntent p=PendingIntent.getActivity(this,9201,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);startActivityAndCollapse(p);}
        else openLegacy(i);
    }
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation") private void openLegacy(Intent intent){startActivityAndCollapse(intent);}
}
