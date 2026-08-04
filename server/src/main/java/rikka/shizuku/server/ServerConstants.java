package rikka.shizuku.server;

public class ServerConstants {

    public static final int MANAGER_APP_NOT_FOUND = 50;

    // The privileged process's name. MUST stay identical to SERVER_NAME in
    // manager/src/main/jni/starter.cpp: the starter finds and kills an existing server by comparing
    // this string against /proc/<pid>'s name, so a drift between the two makes the sweep silently
    // match nothing and every start leaves the previous server alive.
    public static final String SERVER_NAME = "shizuku_plus_server";

    // Exit code used when another server already holds the single-instance lock. Distinct from
    // MANAGER_APP_NOT_FOUND so a stood-down duplicate is not mistaken for a broken install.
    public static final int ALREADY_RUNNING = 51;

    public static final String PERMISSION = "af.shizuku.plus.permission.API_V23";
    public static final String PERMISSION_LEGACY = "af.shizuku.manager.permission.API_V23";
    public static final String PERMISSION_ORIGINAL = "moe.shizuku.manager.permission.API_V23";

    /**
     * True for any spelling of the Shizuku API permission. Holding it is what authorises a client,
     * so no client-facing grant or revoke route may hand it out or take it away; only the
     * manager's consent flow does that.
     */
    public static boolean isApiPermission(String permission) {
        return PERMISSION.equals(permission)
                || PERMISSION_LEGACY.equals(permission)
                || PERMISSION_ORIGINAL.equals(permission);
    }

    // Both the Plus and Drop-In flavors share this same server binary but ship under different
    // application ids. This defaults to the Plus id; ShizukuService.getManagerApplicationInfo()
    // corrects it at startup to whichever flavor is actually installed, since a Drop-In-only
    // install would otherwise never find "the manager app" and exit(MANAGER_APP_NOT_FOUND)
    // immediately. Not final so that correction can take effect everywhere this is read.
    public static String MANAGER_APPLICATION_ID = "shiroikuma.shizuku";
    public static final String PLUS_APPLICATION_ID = "shiroikuma.shizuku";
    public static final String DROPIN_APPLICATION_ID = "moe.shizuku.privileged.api";

    // Computed on demand (rather than a constant) because it derives from MANAGER_APPLICATION_ID,
    // which can be corrected after this class is first loaded - a constant would freeze in the
    // default flavor's action string.
    public static String getRequestPermissionAction() {
        return MANAGER_APPLICATION_ID + ".intent.action.REQUEST_PERMISSION";
    }

    public static final int BINDER_TRANSACTION_getApplications = 10001;
    public static final int BINDER_TRANSACTION_isCustomApiEnabled = 10002;
    public static final int BINDER_TRANSACTION_getDhizukuBinder = 10003;
    // Direct getter for the running server's patch version. The patch version is otherwise only
    // delivered via the oneway bindApplication callback, which the manager's own client doesn't
    // reliably receive; this lets it (and any client) read it directly, like getVersion()/getUid().
    public static final int BINDER_TRANSACTION_getServerPatchVersion = 10004;

    // Privileged runtime permission grant/revoke. In root mode these call the permission manager
    // directly via Android17Compat; in ADB mode the shell UID can grant dangerous permissions.
    // Both require the calling app to hold the Shizuku+ API permission.
    public static final int BINDER_TRANSACTION_grantRuntimePermission = 10005;
    public static final int BINDER_TRANSACTION_revokeRuntimePermission = 10006;

    // The build (versionCode) of the running server's own code. The server outlives an app update
    // and can be started from outside the app, so only it knows this (#729). Servers older than this
    // query return false from transact().
    public static final int BINDER_TRANSACTION_getServerBuild = 10007;
}
