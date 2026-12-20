package cn.voicemate.android.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val GITHUB_URL = "https://github.com/yu351317720/voicemate"

/**
 * 应用最下端页脚：GitHub 地址 + 点赞提示；点击整行在浏览器打开仓库。
 * 调用方先放一个 Spacer(weight(1f)) 把它顶到屏幕底部。
 */
@Composable
fun GitHubFooter() {
    val ctx = LocalContext.current
    Spacer(Modifier.height(10.dp))
    Text(
        "github.com/yu351317720/voicemate\n如果帮到你，去 GitHub 点个 ⭐ 赞吧，谢谢！",
        fontSize = 11.sp,
        color = androidx.compose.ui.graphics.Color(0xFF94A3B8),
        textAlign = TextAlign.Center,
        lineHeight = 16.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
                }
            }
            .padding(bottom = 6.dp),
    )
}