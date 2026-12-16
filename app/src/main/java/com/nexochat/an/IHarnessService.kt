package com.nexochat

/**
 * AIDL Stub interface for Shizuku / Root privileged service operations in Nexo Chat.
 */
interface IHarnessService : android.os.IInterface {
    fun getUid(): Int
    fun exec(cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String
    fun spawnDetached(cmd: Array<String>, env: Array<String>?, dir: String?, logPath: String): Int
    fun isProcessAlive(pid: Int): Boolean
    fun killProcess(pid: Int): Boolean
    fun killTrackedProcess(pid: Int, logPath: String): Boolean
    fun registerCommand(): String
    fun cancelCommand(id: String)
    fun execRegistered(id: String, cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String
    fun rootList(path: String, offset: Int): String
    fun rootRead(path: String): String
    fun rootWrite(path: String, expectedHash: String, text: String): String
    fun activeCommandCount(): Int
    fun cancelActive(): Int
    fun resumeCommands()
    fun exit()

    abstract class Stub : android.os.Binder(), IHarnessService {
        override fun asBinder(): android.os.IBinder = this

        override fun onTransact(code: Int, data: android.os.Parcel, reply: android.os.Parcel?, flags: Int): Boolean {
            return super.onTransact(code, data, reply, flags)
        }

        companion object {
            const val DESCRIPTOR = "com.nexochat.an.IHarnessService"
            fun asInterface(obj: android.os.IBinder?): IHarnessService? {
                if (obj == null) return null
                val iin = obj.queryLocalInterface(DESCRIPTOR)
                if (iin != null && iin is IHarnessService) return iin
                return Proxy(obj)
            }
        }

        private class Proxy(private val remote: android.os.IBinder) : IHarnessService {
            override fun asBinder(): android.os.IBinder = remote
            override fun getUid(): Int {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(1, data, reply, 0)
                    reply.readException()
                    reply.readInt()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun exec(cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeStringArray(cmd)
                    data.writeStringArray(env)
                    data.writeString(dir)
                    data.writeInt(maxBytes)
                    data.writeInt(timeoutMs)
                    remote.transact(2, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun spawnDetached(cmd: Array<String>, env: Array<String>?, dir: String?, logPath: String): Int {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeStringArray(cmd)
                    data.writeStringArray(env)
                    data.writeString(dir)
                    data.writeString(logPath)
                    remote.transact(3, data, reply, 0)
                    reply.readException()
                    reply.readInt()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun isProcessAlive(pid: Int): Boolean {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeInt(pid)
                    remote.transact(4, data, reply, 0)
                    reply.readException()
                    reply.readInt() != 0
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun killProcess(pid: Int): Boolean {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeInt(pid)
                    remote.transact(5, data, reply, 0)
                    reply.readException()
                    reply.readInt() != 0
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun killTrackedProcess(pid: Int, logPath: String): Boolean {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeInt(pid)
                    data.writeString(logPath)
                    remote.transact(6, data, reply, 0)
                    reply.readException()
                    reply.readInt() != 0
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun registerCommand(): String {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(7, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun cancelCommand(id: String) {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(id)
                    remote.transact(8, data, reply, 0)
                    reply.readException()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun execRegistered(id: String, cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(id)
                    data.writeStringArray(cmd)
                    data.writeStringArray(env)
                    data.writeString(dir)
                    data.writeInt(maxBytes)
                    data.writeInt(timeoutMs)
                    remote.transact(9, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun rootList(path: String, offset: Int): String {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(path)
                    data.writeInt(offset)
                    remote.transact(10, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun rootRead(path: String): String {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(path)
                    remote.transact(11, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun rootWrite(path: String, expectedHash: String, text: String): String {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.queryLocalInterface(DESCRIPTOR)
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(path)
                    data.writeString(expectedHash)
                    data.writeString(text)
                    remote.transact(12, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun activeCommandCount(): Int {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(13, data, reply, 0)
                    reply.readException()
                    reply.readInt()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun cancelActive(): Int {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(14, data, reply, 0)
                    reply.readException()
                    reply.readInt()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun resumeCommands() {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(15, data, reply, 0)
                    reply.readException()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            override fun exit() {
                val data = android.os.Parcel.obtain()
                val reply = android.os.Parcel.obtain()
                try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(16, data, reply, 0)
                    reply.readException()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
        }
    }
}
