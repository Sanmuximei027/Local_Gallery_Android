package com.example.localgallery

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import com.example.localgallery.ui.theme.LocalGalleryTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // 🌟 设置全局支持 GIF 的 ImageLoader
        val imageLoader = ImageLoader.Builder(this)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            // 🌟 解决内存溢出闪退：由于开启了 GIF 自动播放，这里必须设置图片缓存和硬件加速控制，防止同时播放太多 GIF 导致 OOM
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .allowHardware(false) // 禁用硬件解码，对于部分大体积 GIF 极容易引发底层硬件崩溃，软解更稳定
            .build()
        Coil.setImageLoader(imageLoader)

        enableEdgeToEdge()
        setContent {
            LocalGalleryTheme {
                val navController = rememberNavController()
                // 全局共享的 ViewModel，实现状态持久化和“零延迟”跳转
                val galleryViewModel: GalleryViewModel = viewModel()
                
                val context = LocalContext.current
                LaunchedEffect(Unit) {
                    galleryViewModel.loadSettings(context)
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // 全局自定义壁纸 (现在完美支持静态图和 GIF 动图了)
                    if (galleryViewModel.customWallpaperUri != null) {
                        AsyncImage(
                            model = galleryViewModel.customWallpaperUri,
                            contentDescription = "Background Wallpaper",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // 暗色遮罩，保证上层文字可见 (支持动态护眼)
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
                    }

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent // 让 Scaffold 变透明，透出背景
                    ) { innerPadding ->
                        GalleryNavHost(
                            navController = navController,
                            viewModel = galleryViewModel,
                            innerPadding = innerPadding // 修复半透明漏底：把 padding 往下传，别在 NavHost 这里统一套
                        )
                    }
                }
            }
        }
    }
}

// 🌟 导航中心
@Composable
fun GalleryNavHost(navController: NavHostController, viewModel: GalleryViewModel, innerPadding: PaddingValues) {
    NavHost(navController = navController, startDestination = "splash") {
        
        // 【0. 闪屏动画页】
        composable("splash") {
            SplashScreen(navController = navController)
        }

        // Figma 第一阶段：最近、相册、Tag 的主框架。旧界面保留在 home 路由。
        composable("pichub") {
            PicHubScreen(viewModel = viewModel, navController = navController, contentPadding = innerPadding)
        }

        // 【1. 首页：网格展示大封面 (主分类)】
        composable("home") {
            HomeScreen(viewModel = viewModel, navController = navController, modifier = Modifier.padding(innerPadding))
        }
        
        // 【2. 子分类相册页：展示主分类下的各个合集/章节】
        composable("sub_album_list") {
            SubAlbumListScreen(viewModel = viewModel, navController = navController, modifier = Modifier.padding(innerPadding))
        }
        
        // 【3. 相册详情页：网格展示具体子相册内的所有照片】
        composable("album_detail") {
            AlbumDetailScreen(viewModel = viewModel, navController = navController, modifier = Modifier.padding(innerPadding))
        }

        // 【4. 沉浸式全屏图册：支持左右滑动翻页】(🌟 这里不加 innerPadding，实现真正的 100% 满屏无缝黑色背景)
        composable("fullscreen_pager") {
            FullScreenPagerScreen(viewModel = viewModel, navController = navController)
        }

        // 【5. 设置页】
        composable("settings") {
            SettingsScreen(viewModel = viewModel, navController = navController, contentPadding = innerPadding)
        }
    }
}
