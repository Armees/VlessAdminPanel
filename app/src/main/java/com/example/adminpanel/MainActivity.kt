package com.example.adminpanel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var ssh: SshClient
    private lateinit var host: String
    private lateinit var user: String
    private lateinit var pass: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        host = intent.getStringExtra("host") ?: ""
        user = intent.getStringExtra("user") ?: ""
        pass = intent.getStringExtra("pass") ?: ""

        val tvConnected = findViewById<TextView>(R.id.tv_connected)
        val etConfig = findViewById<EditText>(R.id.et_config)
        val btnSave = findViewById<Button>(R.id.btn_save)
        val btnRestart = findViewById<Button>(R.id.btn_restart)
        val btnStatus = findViewById<Button>(R.id.btn_status)
        val tvOutput = findViewById<TextView>(R.id.tv_output)
        val btnGenLinks = findViewById<Button>(R.id.btn_gen_links)
        val tvLinks = findViewById<TextView>(R.id.tv_links)
        val etCmd = findViewById<EditText>(R.id.et_cmd)
        val btnRun = findViewById<Button>(R.id.btn_run)
        val btnDisconnect = findViewById<Button>(R.id.btn_disconnect)

        tvConnected.text = "$user@${host}"

        // connect ssh on background
        thread {
            try {
                ssh = SshClient(host, 22, user, pass)
                ssh.connect(10000)
                runOnUiThread { tvOutput.text = "SSH connected" }
                // load config immediately
                loadConfigToEditor(etConfig, tvOutput)
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread { tvOutput.text = "SSH connect failed: ${e.message}" }
            }
        }

        btnSave.setOnClickListener {
            val content = etConfig.text.toString()
            tvOutput.text = "Uploading..."
            thread {
                try {
                    // backup original
                    ssh.execCommand("cp /usr/local/etc/xray/config.json /usr/local/etc/xray/config.json.bak || true")
                    ssh.sftpPut("/usr/local/etc/xray/config.json", content)
                    // restart xray
                    val out = ssh.execCommand("systemctl restart xray && systemctl status xray --no-pager -l | sed -n '1,150p'")
                    runOnUiThread {
                        tvOutput.text = "Saved and restarted:\n$out"
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    runOnUiThread { tvOutput.text = "Save failed: ${e.message}" }
                }
            }
        }

        btnRestart.setOnClickListener {
            tvOutput.text = "Restarting xray..."
            thread {
                try {
                    val out = ssh.execCommand("systemctl restart xray && systemctl status xray --no-pager -l | sed -n '1,150p'")
                    runOnUiThread { tvOutput.text = out }
                } catch (e: Exception) {
                    e.printStackTrace()
                    runOnUiThread { tvOutput.text = "Restart failed: ${e.message}" }
                }
            }
        }

        btnStatus.setOnClickListener {
            tvOutput.text = "Checking status..."
            thread {
                try {
                    val out = ssh.execCommand("systemctl status xray --no-pager -l")
                    runOnUiThread { tvOutput.text = out }
                } catch (e: Exception) {
                    e.printStackTrace()
                    runOnUiThread { tvOutput.text = "Status failed: ${e.message}" }
                }
            }
        }

        btnGenLinks.setOnClickListener {
            tvLinks.text = "Generating..."
            thread {
                try {
                    val cfg = ssh.sftpGet("/usr/local/etc/xray/config.json")
                    val links = generateVlessLinksFromConfig(cfg, host)
                    runOnUiThread { tvLinks.text = links.joinToString("\n\n") }
                } catch (e: Exception) {
                    e.printStackTrace()
                    runOnUiThread { tvLinks.text = "Gen failed: ${e.message}" }
                }
            }
        }

        tvLinks.setOnLongClickListener { view ->
            val textToCopy = (view as TextView).text.toString()

            // Копирование в буфер обмена
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Copied Text", textToCopy)
            clipboard.setPrimaryClip(clip)

            // Визуальная обратная связь
            Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show()

            true // Важно: возвращаем true, чтобы обработка завершилась
        }

        btnRun.setOnClickListener {
            val cmd = etCmd.text.toString()
            if (cmd.isBlank()) { tvOutput.text = "Empty command"; return@setOnClickListener }
            tvOutput.text = "Running..."
            thread {
                try {
                    val out = ssh.execCommand(cmd)
                    runOnUiThread { tvOutput.text = out }
                } catch (e: Exception) {
                    e.printStackTrace()
                    runOnUiThread { tvOutput.text = "Run failed: ${e.message}" }
                }
            }
        }

        btnDisconnect.setOnClickListener {
            thread {
                try {
                    ssh.disconnect()
                } catch (_: Exception) {}
                runOnUiThread { finish() }
            }
        }
    }

    private fun loadConfigToEditor(etConfig: EditText, tvOutput: TextView) {
        try {
            val cfg = ssh.sftpGet("/usr/local/etc/xray/config.json")
            runOnUiThread { etConfig.setText(cfg); tvOutput.text = "Loaded config" }
        } catch (e: Exception) {
            e.printStackTrace()
            runOnUiThread { tvOutput.text = "Load config failed: ${e.message}" }
        }
    }

    private fun generateVlessLinksFromConfig(configJson: String, serverIp: String): List<String> {
        val out = mutableListOf<String>()
        try {
            val jo = JSONObject(configJson)
            val inb = jo.getJSONArray("inbounds")
            for (i in 0 until inb.length()) {
                val inbound = inb.getJSONObject(i)
                val port = inbound.optInt("port", -1)
                val stream = inbound.getJSONObject("streamSettings")
                val security = stream.optString("security", "")
                if (security != "reality") continue
                val reality = stream.getJSONObject("realitySettings")
                val serverNamesArr = reality.getJSONArray("serverNames")
                val sni = serverNamesArr.getString(0)
                val shortIds = reality.getJSONArray("shortIds")
                val sid = shortIds.getString(0)
                val privateKey = reality.getString("privateKey")
                // Need public key for client (pbk). We cannot compute public key here from private on device.
                // Instead we assume user pasted public key in config or uses same value. We'll use placeholder pbk=PRIVATE_KEY (user must replace).
                // But many setups store only privateKey on server and public key is generated during xray x25519. We will just put pbk=PRIVATE_KEY (ask user to replace).
                val uuid = inbound.getJSONObject("settings").getJSONArray("clients").getJSONObject(0).getString("id")
                val pbk = "PUT_PUBLIC_KEY_HERE"
                val link = "vless://$uuid@$serverIp:$port?encryption=none&security=reality&sni=$sni&pbk=$pbk&sid=$sid&fp=chrome&type=tcp#${sni}_$port"
                out.add(link)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return out
    }
}
