// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.app.Activity;
import android.os.Bundle;
import android.view.MenuItem;
import android.widget.LinearLayout;

/** Support, community, donations and credits, opened from Settings > About phone. */
public final class SupportActivity extends Activity {
    private final SuiteTerminal terminal = new SuiteTerminal();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.page(this, R.string.support_title);
        SuiteAbout.populate(this, page, terminal, state == null);
        Ui.scroll(this, page);
    }

    @Override protected void onDestroy() {
        terminal.cancel();
        super.onDestroy();
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }
}
