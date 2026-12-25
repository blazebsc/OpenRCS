// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.app.role.RoleManager;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.openrcs.probe.RcsCapabilityProbe;
import org.openrcs.sdk.BackendReport;

import java.util.List;

/** Conversation list. Refreshes via ContentObserver; never caches history. */
public class MainActivity extends AppCompatActivity {

    private ConversationAdapter adapter;
    private ConversationStore store;
    private TextView roleBanner;
    private TextView rcsBanner;
    private TextView consentList;
    private android.widget.EditText consentPackage;
    private boolean smsRoleHeld;

    private final ActivityResultLauncher<Intent> roleRequest =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    result -> refresh());

    private final ActivityResultLauncher<String[]> contactsRequest =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> refreshList());

    private final ContentObserver observer =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    refreshList();
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        store = new ConversationStore(getContentResolver());
        roleBanner = findViewById(R.id.roleBanner);
        rcsBanner = findViewById(R.id.rcsBanner);
        consentList = findViewById(R.id.consentList);
        consentPackage = findViewById(R.id.consentPackage);
        findViewById(R.id.consentGrant).setOnClickListener(v -> setConsent(true));
        findViewById(R.id.consentRevoke).setOnClickListener(v -> setConsent(false));
        renderConsent();
        RecyclerView list = findViewById(R.id.conversations);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ConversationAdapter(this, threadId -> {
            Intent intent = new Intent(this, ThreadActivity.class);
            intent.putExtra(ThreadActivity.EXTRA_THREAD_ID, threadId);
            startActivity(intent);
        });
        list.setAdapter(adapter);
        getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer);
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            contactsRequest.launch(new String[]{android.Manifest.permission.READ_CONTACTS});
        }
    }

    @Override
    protected void onDestroy() {
        getContentResolver().unregisterContentObserver(observer);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        smsRoleHeld = isSmsRoleHeld();
        if (!smsRoleHeld && isRoleRequestable()) {
            roleBanner.setVisibility(View.VISIBLE);
            roleBanner.setText(R.string.request_sms_role);
            roleBanner.setOnClickListener(v -> requestSmsRole());
        } else {
            roleBanner.setVisibility(smsRoleHeld ? View.GONE : View.VISIBLE);
            roleBanner.setOnClickListener(null);
        }
        BackendReport report = ((OpenRcsApp) getApplication()).backendReport(smsRoleHeld);
        RcsCapabilityProbe.ProbeReport probe = RcsCapabilityProbe.run(this);
        android.util.Log.i("OpenRCS-Probe", probe.toString());
        StringBuilder banner = new StringBuilder(
                getString(R.string.rcs_unavailable, report.rcsDetail()));
        for (RcsCapabilityProbe.PackageFinding finding : probe.packages()) {
            banner.append("\n").append(finding.packageName())
                    .append(": installed=").append(finding.installed())
                    .append(" enabled=").append(finding.enabled());
        }
        banner.append("\nIMS classes=").append(probe.hasTelephonyImsClasses())
                .append(" UCE=").append(probe.hasRcsUceAdapter())
                .append(" sdk=").append(probe.sdkInt());
        rcsBanner.setText(banner.toString());
        refreshList();
    }

    private boolean isSmsRoleHeld() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = getSystemService(RoleManager.class);
            return roles != null && roles.isRoleHeld(RoleManager.ROLE_SMS);
        }
        return getPackageName().equals(
                Telephony.Sms.getDefaultSmsPackage(this));
    }

    private boolean isRoleRequestable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = getSystemService(RoleManager.class);
            return roles != null && roles.isRoleAvailable(RoleManager.ROLE_SMS);
        }
        return true;
    }

    private void requestSmsRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null) {
                roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_SMS));
                return;
            }
        }
        Intent intent = new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT);
        intent.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, getPackageName());
        roleRequest.launch(intent);
    }

    /** Binder consent grants: same prefs HostService.checkCaller reads. */
    private void setConsent(boolean grant) {
        String pkg = consentPackage.getText().toString().trim();
        if (pkg.isEmpty()) {
            return;
        }
        android.content.SharedPreferences.Editor editor =
                getSharedPreferences(HostService.PREFS_CONSENT, MODE_PRIVATE).edit();
        if (grant) {
            editor.putBoolean(pkg, true);
        } else {
            editor.remove(pkg);
        }
        editor.apply();
        renderConsent();
    }

    private void renderConsent() {
        java.util.List<String> granted = new java.util.ArrayList<>();
        java.util.Map<String, ?> all =
                getSharedPreferences(HostService.PREFS_CONSENT, MODE_PRIVATE).getAll();
        for (java.util.Map.Entry<String, ?> entry : all.entrySet()) {
            if (Boolean.TRUE.equals(entry.getValue())) {
                granted.add(entry.getKey());
            }
        }
        java.util.Collections.sort(granted);
        android.util.Log.i("OpenRCS-Consent", "consented=" + granted);
        consentList.setText(granted.isEmpty() ? "(none)" : android.text.TextUtils.join(", ", granted));
    }

    private void refreshList() {
        List<ConversationStore.ConversationRow> rows =
                smsRoleHeld ? store.conversations() : java.util.Collections.<ConversationStore.ConversationRow>emptyList();
        adapter.setRows(rows);
    }
}
