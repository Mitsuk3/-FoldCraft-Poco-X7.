package com.tungsten.fcl.terracotta;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.gson.reflect.TypeToken;
import com.tungsten.fcl.R;
import com.tungsten.fcl.terracotta.profile.ProfileKind;
import com.mio.util.AndroidUtilKt;
import com.tungsten.fcl.util.RequestCodes;
import com.tungsten.fclcore.fakefx.beans.InvalidationListener;
import com.tungsten.fclcore.fakefx.beans.property.ReadOnlyObjectProperty;
import com.tungsten.fclcore.fakefx.beans.property.ReadOnlyObjectWrapper;
import com.tungsten.fclcore.task.Schedulers;
import com.tungsten.fclcore.util.InvocationDispatcher;
import com.tungsten.fclcore.util.Lang;
import com.tungsten.fclcore.util.Logging;
import com.tungsten.fclcore.util.gson.JsonUtils;
import com.tungsten.fcllibrary.component.FCLActivity;
import com.tungsten.fcllibrary.component.ResultListener;

import net.burningtnt.terracotta.TerracottaAndroidAPI;

import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;

public class Terracotta {

    public enum TerracottaMode {
        HOST,
        GUEST
    }

    private static boolean initialized = false;
    private static TerracottaAndroidAPI.Metadata metadata = null;
    private static volatile TerracottaMode mode = null;
    private static InvalidationListener notificationListener = null;
    private static final android.os.Handler UI = new android.os.Handler(android.os.Looper.getMainLooper());
    private static java.lang.ref.WeakReference<FCLActivity> currentActivity = new java.lang.ref.WeakReference<>(null);
    private static boolean notificationAttached;
    private static volatile boolean recovering;
    private static int recoveryGeneration;
    private static int attempts;
    private static String sessionRoom, sessionPlayer;
    private static volatile String diagnostic = "P2P aguardando conexão";

    public static boolean isRecovering() {
        return recovering || (mode != null && attempts > 0 &&
                !(attempts >= 3 && stateProperty().get() instanceof TerracottaState.Exception));
    }
    static void onVpnServiceLost() {
        UI.post(() -> {
            diagnostic = "VPN encerrada inesperadamente";
            retryTunnel();
        });
    }
    public static String diagnostic(Context context) {
        String network = "indisponível";
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network n = cm.getActiveNetwork();
            android.net.NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
            if (caps != null) network = caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                    ? "Wi-Fi" : caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
                    ? "Dados móveis" : caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)
                    ? "VPN" : "Outra rede";
        } catch (RuntimeException ignored) {}
        return "Rede: " + network + "\n" + TerracottaNodeList.diagnostic()
                + "\nVPN: " + (TerracottaVPNService.isRunning() ? "ativa" : "inativa")
                + "\n" + diagnostic;
    }

    private static void cancelRecovery() {
        recoveryGeneration++;
        recovering = false;
        attempts = 0;
        sessionRoom = null;
        sessionPlayer = null;
        mode = null;
        com.tungsten.fcl.ui.multiplayer.PocoLobby.stopP2PGuestHeartbeat();
    }

    private static void rejectPendingVpn() {
        try { TerracottaAndroidAPI.getPendingVpnServiceRequest().reject(); }
        catch (IllegalStateException ignored) {}
    }

    private static void retryTunnel() {
        FCLActivity a = currentActivity.get();
        if (a == null || a.isFinishing() || a.isDestroyed() || mode == null
                || recovering || attempts >= 3) return;
        if (mode == TerracottaMode.GUEST && sessionRoom == null) return;
        // Explicit permission denial/revocation clears mode and cancels retries.
        // Initial discovery may fail before Android ever requests VPN permission.
        recovering = true;
        int token = recoveryGeneration;
        int attempt = ++attempts;
        diagnostic = "Reconectando P2P (" + attempt + "/3)";
        Toast.makeText(a, diagnostic, Toast.LENGTH_SHORT).show();
        UI.postDelayed(() -> {
            if (token != recoveryGeneration || !recovering) return;
            if (a.isFinishing() || a.isDestroyed()) { cancelRecovery(); return; }
            rejectPendingVpn();
            stopNotificationListener();
            stopTerracottaVpn(a);
            Lang.thread(() -> {
                try {
                    TerracottaAndroidAPI.setWaiting();
                    java.util.ArrayList<String> nodes = new java.util.ArrayList<>();
                    for (java.net.URI node : TerracottaNodeList.fetch()) nodes.add(node.toString());
                    UI.post(() -> resumeTunnel(a, token, nodes, 0));
                } catch (RuntimeException e) {
                    UI.post(() -> recoveryFailed(token, e.getClass().getSimpleName()));
                }
            }, "AstraP2PRecovery", true);
        }, 2000L * (1L << (attempt - 1)));
    }

    private static void recoveryFailed(int token, String reason) {
        if (token != recoveryGeneration) return;
        recovering = false;
        diagnostic = "Falha P2P: " + reason;
        retryTunnel();
    }

    private static void resumeTunnel(FCLActivity a, int token, List<String> nodes, int polls) {
        if (token != recoveryGeneration || !recovering) return;
        if (a.isFinishing() || a.isDestroyed()) {
            cancelRecovery();
            return;
        }
        if (!(stateProperty().get() instanceof TerracottaState.Waiting)
                || TerracottaVPNService.isRunning()) {
            if (polls >= 50) { recoveryFailed(token, "túnel não finalizou"); return; }
            UI.postDelayed(() -> resumeTunnel(a, token, nodes, polls + 1), 200);
            return;
        }
        if (mode == TerracottaMode.GUEST) {
            com.tungsten.fcl.ui.multiplayer.PocoLobby.resolveP2PTarget(a, sessionRoom,
                    target -> startRecoveredTunnel(token, nodes, target));
        } else {
            startRecoveredTunnel(token, nodes, sessionRoom);
        }
    }

    private static void startRecoveredTunnel(int token, List<String> nodes, String target) {
        if (token != recoveryGeneration || !recovering) return;
        FCLActivity a = currentActivity.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) {
            cancelRecovery();
            return;
        }
        if (!(stateProperty().get() instanceof TerracottaState.Waiting)) {
            recoveryFailed(token, "estado do túnel mudou");
            return;
        }
        try {
            List<String> extra = nodes.isEmpty() ? null : nodes;
            if (mode == TerracottaMode.HOST) {
                TerracottaAndroidAPI.setScanning(sessionRoom, sessionPlayer, extra);
            } else if (!TerracottaAndroidAPI.setGuesting(target, sessionPlayer, extra)) {
                recovering = false;
                diagnostic = "Convite P2P inválido";
                return;
            }
            if (mode == TerracottaMode.GUEST) sessionRoom = target;
            recovering = false;
        } catch (RuntimeException e) {
            recoveryFailed(token, e.getClass().getSimpleName());
        }
    }

    private static final AtomicReference<TerracottaState.Ready> STATE_V = new AtomicReference<>(null);
    private static final ReadOnlyObjectWrapper<TerracottaState.Ready> STATE = new ReadOnlyObjectWrapper<>(STATE_V.get());
    private static final InvocationDispatcher<TerracottaState.Ready> STATE_D = InvocationDispatcher.runOn(Schedulers.androidUIThread(), STATE::set);

    private static final int TERRACOTTA_USER_NOTICE_VERSION = 1;

    @Nullable
    public static TerracottaMode getMode() {
        return mode;
    }

    public static ReadOnlyObjectProperty<TerracottaState.Ready> stateProperty() {
        return STATE.getReadOnlyProperty();
    }

    public static int getUserNoticeVersion() {
        return TERRACOTTA_USER_NOTICE_VERSION;
    }

    public static void initialize(FCLActivity context) {
        currentActivity = new java.lang.ref.WeakReference<>(context);
        if (initialized)
            return;

        notificationListener = observable -> {
            TerracottaState.Ready state = stateProperty().get();
            if (state != null && !(state instanceof TerracottaState.Waiting)) {
                String stateText = AndroidUtilKt.getLocalizedText(context, "terracotta_status_" + state);
                FCLActivity a = currentActivity.get();
                if (a != null && TerracottaVPNService.isRunning()) updateVpnNotificationState(a, stateText);
            }
        };

        metadata = TerracottaAndroidAPI.initialize(context, () -> UI.post(() -> {
            FCLActivity a = currentActivity.get();
            if (a == null || a.isFinishing() || a.isDestroyed() || mode == null) {
                rejectPendingVpn();
                return;
            }
            try {
                startTerracottaVpn(a);
                startNotificationListener();
            } catch (RuntimeException e) {
                rejectPendingVpn();
                diagnostic = "Falha ao iniciar VPN: " + e.getClass().getSimpleName();
            }
        }));

        stateProperty().addListener((observable, oldState, newState) -> {
            if (newState instanceof TerracottaState.HostOK) {
                sessionRoom = ((TerracottaState.HostOK) newState).getCode();
                attempts = 0;
                recovering = false;
                diagnostic = "Túnel P2P conectado (host)";
                FCLActivity a = currentActivity.get();
                if (a != null) com.tungsten.fcl.ui.multiplayer.PocoLobby.publishNative(a, sessionRoom);
            } else if (newState instanceof TerracottaState.GuestOK) {
                attempts = 0;
                recovering = false;
                diagnostic = "Túnel P2P conectado (convidado)";
                FCLActivity a = currentActivity.get();
                if (a != null) com.tungsten.fcl.ui.multiplayer.PocoLobby.keepP2PGuestAlive(a);
            } else if (newState instanceof TerracottaState.Exception) {
                TerracottaState.Exception.Type type = ((TerracottaState.Exception) newState).getType();
                diagnostic = "Terracotta/EasyTier: " + type.name();
                if (type != TerracottaState.Exception.Type.SCAFFOLDING_INVALID_RESPONSE) retryTunnel();
            }
        });

        Lang.thread(() -> {
            String previousJson = null;
            while (true) {
                TerracottaState.Ready state = STATE_V.get();
                try {
                String stateJson = TerracottaAndroidAPI.getState();
                // The API exposes the latest state snapshot, not the game network tick.
                if (stateJson != null && !stateJson.equals(previousJson)) {
                    int index = state == null ? -1 : state.index;
                    TerracottaState.Ready next = JsonUtils.fromNonNullJson(stateJson, new TypeToken<TerracottaState.Ready>() {
                    }.getType());
                    if (next.index > index) {
                        compareAndSet(state, next);
                    }
                    previousJson = stateJson;
                }
                } catch (RuntimeException e) {
                    diagnostic = "Leitura do estado P2P: " + e.getClass().getSimpleName();
                    LockSupport.parkNanos(500_000_000L);
                }
                TerracottaState.Ready current = STATE_V.get();
                LockSupport.parkNanos(current instanceof TerracottaState.Waiting
                        ? 100_000_000L : 20_000_000L);
            }
        }, "Terracotta Background Daemon", true);

        initialized = true;
    }

    public static void setWaiting(Context context, boolean manual) {
        if (!initialized)
            return;

        cancelRecovery();
        rejectPendingVpn();
        stopNotificationListener();
        if (manual)
            stopTerracottaVpn(context);
        TerracottaAndroidAPI.setWaiting();
    }

    public static void setScanning(@Nullable String room, @Nullable String player, @Nullable List<String> extraNodes) throws Exception {
        if (!initialized)
            throw new Exception("initialize Terracotta first!");
        if (!(stateProperty().get() instanceof TerracottaState.Waiting))
            throw new Exception("reset state to waiting first!");

        cancelRecovery();
        mode = TerracottaMode.HOST;
        sessionRoom = room;
        sessionPlayer = player;
        diagnostic = "Criando túnel P2P";
        TerracottaAndroidAPI.setScanning(room, player, extraNodes == null || extraNodes.isEmpty() ? null : extraNodes);
    }

    public static boolean setGuesting(String room, @Nullable String player, @Nullable List<String> extraNodes) throws Exception {
        if (!initialized)
            throw new Exception("initialize Terracotta first!");
        if (!(stateProperty().get() instanceof TerracottaState.Waiting))
            throw new Exception("reset state to waiting first!");

        cancelRecovery();
        mode = TerracottaMode.GUEST;
        sessionRoom = room;
        sessionPlayer = player;
        diagnostic = "Conectando ao anfitrião";
        boolean ok = TerracottaAndroidAPI.setGuesting(room, player, extraNodes == null || extraNodes.isEmpty() ? null : extraNodes);
        if (!ok) cancelRecovery();
        return ok;
    }

    public static String parseException(Context context, TerracottaState.Exception e) {
        return AndroidUtilKt.getLocalizedText(context, "terracotta_status_exception_desc_" + e.getType().name().toLowerCase(Locale.ROOT));
    }

    public static String parseProfileKind(Context context, ProfileKind kind) {
        return AndroidUtilKt.getLocalizedText(context, "terracotta_player_kind_" + kind.name().toLowerCase(Locale.ROOT));
    }

    public static String parseDifficulty(Context context, TerracottaState.GuestStarting.Difficulty difficulty) {
        return AndroidUtilKt.getLocalizedText(context, "terracotta_difficulty_" + difficulty.name().toLowerCase(Locale.ROOT));
    }

    @Nullable
    public static TerracottaAndroidAPI.RoomType parseRoomCode(String room) {
        if (!initialized || room == null)
            return null;

        return TerracottaAndroidAPI.parseRoomCode(room);
    }

    public static TerracottaAndroidAPI.Metadata getMetadata() {
        return metadata == null ? new TerracottaAndroidAPI.Metadata("unknown", 0, "unknown") : metadata;
    }

    @Nullable
    public static String collectLogs() {
        if (!initialized)
            return null;

        try (Reader reader = TerracottaAndroidAPI.collectLogs();
             StringWriter writer = new StringWriter()) {
            char[] buf = new char[4096];
            int n;
            while ((n = reader.read(buf)) != -1)
                writer.write(buf, 0, n);
            return writer.toString();
        } catch (IOException e) {
            Logging.LOG.log(Level.SEVERE, e.getMessage());
            return "Failed to collect logs: " + e.getMessage();
        }
    }

    /**
     * @deprecated This API is exposed for debug purpose.
     */
    @Deprecated
    public static void testNativePanic() {
        if (!initialized)
            return;

        TerracottaAndroidAPI.panic();
    }

    private static void startNotificationListener() {
        if (!notificationAttached) {
            stateProperty().addListener(notificationListener);
            notificationAttached = true;
        }
    }

    private static void stopNotificationListener() {
        if (notificationAttached) {
            stateProperty().removeListener(notificationListener);
            notificationAttached = false;
        }
    }

    private static void startTerracottaVpn(FCLActivity context) {
        final TerracottaAndroidAPI.VpnServiceRequest original;
        try { original = TerracottaAndroidAPI.getPendingVpnServiceRequest(); }
        catch (IllegalStateException ignored) { return; }
        Intent intent = VpnService.prepare(context);
        if (intent != null) {
            context.startActivityForResult(intent, result -> {
                try {
                    if (TerracottaAndroidAPI.getPendingVpnServiceRequest() != original) {
                        // An explicit denial must also cancel a newer pending retry.
                        if (result.getResultCode() != Activity.RESULT_OK) setWaiting(context, true);
                        return;
                    }
                } catch (IllegalStateException ignored) {
                    if (result.getResultCode() != Activity.RESULT_OK) setWaiting(context, true);
                    return;
                }
                if (result.getResultCode() == Activity.RESULT_OK && mode != null) {
                    try {
                        Intent vpnIntent = new Intent(context, TerracottaVPNService.class).setAction(TerracottaVPNService.ACTION_START);
                        ContextCompat.startForegroundService(context, vpnIntent);
                    } catch (RuntimeException e) {
                        rejectPendingVpn();
                        diagnostic = "Falha ao iniciar VPN: " + e.getClass().getSimpleName();
                    }
                } else {
                    rejectPendingVpn();
                    setWaiting(context, true);
                    Toast.makeText(context, context.getString(R.string.terracotta_permission_vpn), Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            Intent vpnIntent = new Intent(context, TerracottaVPNService.class).setAction(TerracottaVPNService.ACTION_START);
            ContextCompat.startForegroundService(context, vpnIntent);
        }
    }

    private static void stopTerracottaVpn(Context context) {
        if (TerracottaVPNService.isRunning()) {
            Intent intent = new Intent(context, TerracottaVPNService.class).setAction(TerracottaVPNService.ACTION_STOP);
            try { context.startService(intent); }
            catch (RuntimeException e) { context.stopService(intent); }
        }
    }

    private static void updateVpnNotificationState(Context context, String stateText) {
        Intent intent = new Intent(context, TerracottaVPNService.class);
        intent.setAction(TerracottaVPNService.ACTION_UPDATE_STATE);
        intent.putExtra(TerracottaVPNService.EXTRA_STATE_TEXT, stateText);
        if (TerracottaVPNService.isRunning()) {
            try { context.startService(intent); }
            catch (RuntimeException e) { Logging.LOG.log(Level.WARNING, "VPN notification update failed", e); }
        }
    }

    private static void compareAndSet(TerracottaState.Ready previous, TerracottaState.Ready next) {
        if (next == null)
            throw new AssertionError();

        if (STATE_V.compareAndSet(previous, next))
            STATE_D.accept(next);
    }
}
