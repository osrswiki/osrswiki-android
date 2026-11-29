package com.omiyawaki.osrswiki.page

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.Window.OnFrameMetricsAvailableListener
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.os.BundleCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.MarginPageTransformer
import androidx.viewpager2.widget.ViewPager2
import com.omiyawaki.osrswiki.R

class osrsArticleMediaViewerFragment : DialogFragment() {
    companion object {
        const val TAG = "osrsArticleMediaViewer"
        private const val ARG_SESSION = "session"
        private const val JANK_NS = 17_000_000L

        fun newInstance(session: osrsArticleMediaViewerSession): osrsArticleMediaViewerFragment {
            return osrsArticleMediaViewerFragment().apply {
                arguments = Bundle().apply {
                    putParcelable(ARG_SESSION, session)
                }
            }
        }
    }

    data class FrameProbeSnapshot(
        val frameCount: Int,
        val jankyFrameCount: Int,
        val maxFrameNs: Long
    )

    private lateinit var session: osrsArticleMediaViewerSession
    private var pager: ViewPager2? = null
    private var adapter: osrsArticleMediaPagerAdapter? = null
    private var positionView: TextView? = null
    private var captionView: TextView? = null
    private var chrome: LinearLayout? = null
    private var root: View? = null
    private var hasRevealedPager = false
    private var probeFrameCount = 0
    private var probeJankyCount = 0
    private var probeMaxFrameNs = 0L
    private var probing = false
    private val probeHandler = Handler(Looper.getMainLooper())
    private val frameMetricsListener = OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
        if (!probing) {
            return@OnFrameMetricsAvailableListener
        }
        val total = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
        probeFrameCount += 1
        probeMaxFrameNs = maxOf(probeMaxFrameNs, total)
        if (total > JANK_NS) {
            probeJankyCount += 1
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.osrsArticleMediaViewerTheme)
        session = requireNotNull(
            BundleCompat.getParcelable(requireArguments(), ARG_SESSION, osrsArticleMediaViewerSession::class.java)
        )
        isCancelable = true
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK &&
                event.action == android.view.KeyEvent.ACTION_UP
            ) {
                dismissAllowingStateLoss()
                true
            } else {
                false
            }
        }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.dialog_osrs_article_media_viewer, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        root = view.findViewById(R.id.osrs_media_viewer_root)
        pager = view.findViewById(R.id.osrs_media_viewer_pager)
        positionView = view.findViewById(R.id.osrs_media_viewer_position)
        captionView = view.findViewById(R.id.osrs_media_viewer_caption)
        chrome = view.findViewById(R.id.osrs_media_viewer_chrome)
        view.findViewById<ImageButton>(R.id.osrs_media_viewer_close).setOnClickListener {
            dismissAllowingStateLoss()
        }

        val pageAdapter = osrsArticleMediaPagerAdapter(
            host = this,
            items = session.items,
            onDismissDrag = { progress ->
                root?.alpha = 1f - progress * 0.85f
                chrome?.alpha = 1f - progress
            },
            onDismissReleased = { shouldDismiss ->
                if (shouldDismiss) {
                    dismissAllowingStateLoss()
                } else {
                    root?.alpha = 1f
                    chrome?.alpha = 1f
                }
            }
        )
        adapter = pageAdapter
        val viewPager = pager ?: return
        viewPager.adapter = pageAdapter
        viewPager.offscreenPageLimit = 1
        viewPager.setPageTransformer(
            MarginPageTransformer((8 * resources.displayMetrics.density).toInt())
        )
        viewPager.alpha = 0f
        viewPager.setCurrentItem(session.initialIndex.coerceIn(0, session.items.lastIndex), false)
        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                bindChrome(position)
            }
        })
        bindChrome(viewPager.currentItem)
        viewPager.post { revealPagerWhenFitted() }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            window.setDimAmount(1f)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.addFlags(
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            )
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.BLACK
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.BLACK
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val params = window.attributes
                params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = params
            }
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    override fun onDestroyView() {
        stopFrameProbe()
        dialog?.window?.let { window ->
            runCatching { window.removeOnFrameMetricsAvailableListener(frameMetricsListener) }
        }
        pager?.adapter = null
        pager = null
        adapter = null
        positionView = null
        captionView = null
        chrome = null
        root = null
        super.onDestroyView()
    }

    fun currentImageView(): osrsZoomableImageView? {
        return currentPageHolder()?.imageView
    }

    fun currentLoadingView(): ProgressBar? {
        return currentPageHolder()?.loadingView
    }

    fun startFrameProbe() {
        val window = dialog?.window ?: return
        probeFrameCount = 0
        probeJankyCount = 0
        probeMaxFrameNs = 0L
        probing = true
        runCatching {
            window.addOnFrameMetricsAvailableListener(frameMetricsListener, probeHandler)
        }
    }

    fun stopFrameProbe(): FrameProbeSnapshot {
        probing = false
        dialog?.window?.let { window ->
            runCatching { window.removeOnFrameMetricsAvailableListener(frameMetricsListener) }
        }
        return FrameProbeSnapshot(probeFrameCount, probeJankyCount, probeMaxFrameNs)
    }

    private fun currentPageHolder(): osrsArticleMediaPagerAdapter.PageHolder? {
        val viewPager = pager ?: return null
        val recycler = viewPager.getChildAt(0) as? RecyclerView ?: return null
        return recycler.findViewHolderForAdapterPosition(viewPager.currentItem)
            as? osrsArticleMediaPagerAdapter.PageHolder
    }

    private fun bindChrome(position: Int) {
        if (position !in session.items.indices) {
            return
        }
        val item = session.items[position]
        positionView?.text = getString(
            R.string.osrs_media_viewer_position,
            position + 1,
            session.items.size
        )
        captionView?.text = item.caption
        captionView?.visibility = if (item.caption.isBlank()) View.GONE else View.VISIBLE
    }

    private var revealAttempts = 0

    private fun revealPagerWhenFitted() {
        if (hasRevealedPager) {
            return
        }
        revealAttempts += 1
        val image = currentImageView()
        if (image?.isFittedForDisplay() == true || revealAttempts > 120) {
            hasRevealedPager = true
            pager?.animate()?.alpha(1f)?.setDuration(160)?.start()
            return
        }
        pager?.postDelayed({ revealPagerWhenFitted() }, 16)
    }
}
