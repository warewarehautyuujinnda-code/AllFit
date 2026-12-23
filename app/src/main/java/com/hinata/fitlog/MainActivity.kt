package com.hinata.fitlog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.hinata.fitlog.ui.FitLogAppRoot
import com.hinata.fitlog.ui.theme.FitLogTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FitLogTheme {
                FitLogAppRoot()
            }
        }
    }

    // 画面を開いたとき・閉じたときに、記録の写しを自宅のラズパイへ送る。
    // 実際に送るのは Wi-Fi につながっていて、前回から記録が変わっているときだけ（ServerSync）。
    // 開いたときは、送ったあとに Google Health の食事・運動の写しと「今日のおすすめ」も取ってくる。
    override fun onStart() {
        super.onStart()
        (application as FitLogApp).refreshFromServer(manual = false)
        (application as FitLogApp).backUpIfDue()
    }

    override fun onStop() {
        super.onStop()
        (application as FitLogApp).syncToServerInBackground()
    }
}
