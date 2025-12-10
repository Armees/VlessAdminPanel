package com.example.adminpanel

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        val etIp = findViewById<EditText>(R.id.et_ip)
        val etUser = findViewById<EditText>(R.id.et_user)
        val etPass = findViewById<EditText>(R.id.et_pass)
        val btnConnect = findViewById<Button>(R.id.btn_connect)
        val tvStatus = findViewById<TextView>(R.id.tv_status)

        btnConnect.setOnClickListener {
            val ip = etIp.text.toString().trim()
            val user = etUser.text.toString().trim()
            val pass = etPass.text.toString()

            if (ip.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                tvStatus.text = "Fill all fields"
                return@setOnClickListener
            }

            tvStatus.text = "Connecting..."
            thread {
                try {
                    val ssh = SshClient(ip, 22, user, pass)
                    ssh.connect(10000)
                    // quick check
                    val uname = ssh.execCommand("whoami")
                    ssh.disconnect()
                    runOnUiThread {
                        tvStatus.text = "Connected as: ${uname.trim()}"
                        // start main activity
                        val intent = Intent(this@LoginActivity, MainActivity::class.java)
                        intent.putExtra("host", ip)
                        intent.putExtra("user", user)
                        intent.putExtra("pass", pass)
                        startActivity(intent)
                        finish()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    runOnUiThread {
                        tvStatus.text = "Connect failed: ${e.message}"
                    }
                }
            }
        }
    }
}
