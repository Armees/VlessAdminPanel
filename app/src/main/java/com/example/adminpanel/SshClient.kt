package com.example.adminpanel

import com.jcraft.jsch.*
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Vector

class SshClient(
    val host: String,
    val port: Int = 22,
    val user: String,
    val password: String
) {
    private var session: Session? = null

    fun connect(timeoutMs: Int = 10000): Boolean {
        val jsch = JSch()
        session = jsch.getSession(user, host, port)
        session!!.setPassword(password)
        val conf = java.util.Properties()
        conf["StrictHostKeyChecking"] = "no"
        session!!.setConfig(conf)
        session!!.timeout = timeoutMs
        session!!.connect(timeoutMs)
        return session!!.isConnected
    }

    fun disconnect() {
        try {
            session?.disconnect()
        } catch (e: Exception) { }
    }

    // execute command, return output (stdout+stderr)
    fun execCommand(cmd: String, timeoutMs: Int = 20000): String {
        val s = session ?: throw IllegalStateException("Not connected")
        val channel = s.openChannel("exec") as ChannelExec
        channel.setCommand(cmd)
        val baos = ByteArrayOutputStream()
        channel.outputStream = baos
        channel.setErrStream(baos)

        channel.connect()
        // wait for completion
        while (!channel.isClosed) {
            Thread.sleep(50)
        }
        val out = baos.toString("UTF-8")
        channel.disconnect()
        return out
    }

    // sftp download file content as string
    fun sftpGet(path: String): String {
        val s = session ?: throw IllegalStateException("Not connected")
        val ch = s.openChannel("sftp") as ChannelSftp
        ch.connect()
        val input: InputStream = ch.get(path)
        val bytes = input.readBytes()
        input.close()
        ch.disconnect()
        return bytes.toString(Charsets.UTF_8)
    }

    // sftp put string to path (overwrite)
    fun sftpPut(path: String, content: String) {
        val s = session ?: throw IllegalStateException("Not connected")
        val ch = s.openChannel("sftp") as ChannelSftp
        ch.connect()
        val ba = content.toByteArray(Charsets.UTF_8)
        ch.put(ba.inputStream(), path)
        ch.disconnect()
    }
}


