package com.madhesh.watchlink.osmand

import android.content.*
import android.content.pm.PackageManager
import android.os.*

/**
 * Listens to OsmAnd's next-turn updates through its interface for other apps. This is a small
 * client written for one call; it asks OsmAnd for nothing else. Used from the main thread.
 */
class OsmAndLink(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onTurn(type: Int, metres: Int)
        /** OsmAnd closed or the link was lost. */
        fun onClosed()
        fun onState()
    }

    enum class State { OFF, NOT_INSTALLED, STARTING, NOT_ALLOWED, LINKED }

    var state = State.OFF; private set
    private val main = Handler(Looper.getMainLooper())
    private var remote: IBinder? = null
    private var bound = false
    private var callbackId = NONE

    fun start() {
        if (state != State.OFF) return
        bind()
    }

    fun stop() {
        if (callbackId >= 0) call(subscribe = false)
        unbind()
        move(State.OFF)
    }

    /** Tries again after the user installed OsmAnd or gave permission there. */
    fun retry() {
        when (state) {
            State.NOT_INSTALLED -> bind()
            State.NOT_ALLOWED -> subscribe()
            else -> Unit
        }
    }

    private fun bind() {
        val app = installed(context) ?: return move(State.NOT_INSTALLED)
        move(State.STARTING)
        // Android wants the unbind even when binding fails.
        bound = true
        val ok = try {
            context.bindService(Intent(SERVICE).setPackage(app), connection, Context.BIND_AUTO_CREATE)
        } catch (_: SecurityException) { false }
        if (!ok) { unbind(); move(State.NOT_INSTALLED) }
    }

    private fun unbind() {
        if (bound) context.unbindService(connection)
        bound = false; remote = null; callbackId = NONE
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            if (!bound) return
            remote = service
            subscribe()
        }

        // Android reconnects by itself when OsmAnd starts again.
        override fun onServiceDisconnected(name: ComponentName) {
            if (!bound) return
            remote = null; callbackId = NONE
            move(State.STARTING)
            listener.onClosed()
        }

        // After an OsmAnd update the old binding never comes back.
        override fun onBindingDied(name: ComponentName) {
            if (!bound) return
            unbind()
            listener.onClosed()
            bind()
        }
    }

    private fun subscribe() {
        callbackId = call(subscribe = true)
        move(if (callbackId >= 0) State.LINKED else State.NOT_ALLOWED)
    }

    /** Returns OsmAnd's number for this subscription; negative when it refuses. */
    private fun call(subscribe: Boolean): Long {
        val service = remote ?: return NONE
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(INTERFACE)
            data.writeInt(1)
            data.writeBundle(Bundle().apply { putLong("callbackId", callbackId); putBoolean("subscribeToUpdates", subscribe) })
            data.writeStrongBinder(callback)
            if (!service.transact(REGISTER_FOR_NAVIGATION, data, reply, 0)) return NONE
            reply.readException()
            reply.readLong()
        } catch (_: RemoteException) { NONE } catch (_: RuntimeException) { NONE } finally {
            data.recycle(); reply.recycle()
        }
    }

    private val callback = object : Binder() {
        init { attachInterface(null, CALLBACK) }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(CALLBACK)
            if (code == UPDATE_NAVIGATION && data.readInt() != 0) {
                val turn = data.readBundle(javaClass.classLoader)
                val type = turn?.getInt("turnType", -1) ?: -1
                val metres = turn?.getInt("distanceTo", -1) ?: -1
                main.post { if (state == State.LINKED) listener.onTurn(type, metres) }
            }
            reply?.writeNoException()
            return true
        }
    }

    private fun move(to: State) {
        if (state == to) return
        state = to
        listener.onState()
    }

    companion object {
        private const val NONE = -1L
        private const val SERVICE = "net.osmand.aidl.OsmandAidlServiceV2"
        private const val INTERFACE = "net.osmand.aidlapi.IOsmAndAidlInterface"
        private const val CALLBACK = "net.osmand.aidlapi.IOsmAndAidlCallback"
        private const val REGISTER_FOR_NAVIGATION = 66
        private const val UPDATE_NAVIGATION = 5

        fun installed(context: Context) = listOf("net.osmand.plus", "net.osmand").firstOrNull {
            try { context.packageManager.getPackageInfo(it, 0); true } catch (_: PackageManager.NameNotFoundException) { false }
        }

        /** OsmAnd's own permission dialog (5.5 and later); null when this OsmAnd has none. */
        fun permissionRequest(context: Context): Intent? {
            val app = installed(context) ?: return null
            return Intent("net.osmand.aidl.REQUEST_PERMISSIONS").setPackage(app)
                .putExtra("groups", arrayOf("navigation"))
                .takeIf { it.resolveActivity(context.packageManager) != null }
        }
    }
}
