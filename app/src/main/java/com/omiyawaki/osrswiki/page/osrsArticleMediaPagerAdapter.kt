package com.omiyawaki.osrswiki.page

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.request.transition.Transition
import com.omiyawaki.osrswiki.R

class osrsArticleMediaPagerAdapter(
    private val host: Fragment,
    private val items: List<osrsArticleMediaItem>,
    private val onDismissDrag: (Float) -> Unit,
    private val onDismissReleased: (Boolean) -> Unit
) : RecyclerView.Adapter<osrsArticleMediaPagerAdapter.PageHolder>() {

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_osrs_article_media_page, parent, false)
        return PageHolder(view)
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int) {
        holder.bind(items[position])
        val next = items.getOrNull(position + 1)
        val previous = items.getOrNull(position - 1)
        next?.let(::preload)
        previous?.let(::preload)
    }

    override fun onViewRecycled(holder: PageHolder) {
        holder.recycle()
        super.onViewRecycled(holder)
    }

    private fun preload(item: osrsArticleMediaItem) {
        if (host.context == null) {
            return
        }
        val options = osrsArticleMediaDecode.requestOptions()
        if (item.thumbnailUrl.isNotBlank() && item.thumbnailUrl != item.originalUrl) {
            Glide.with(host)
                .load(item.thumbnailUrl)
                .apply(options)
                .preload()
        }
        Glide.with(host)
            .load(item.originalUrl.ifBlank { item.thumbnailUrl })
            .apply(options)
            .preload()
    }

    inner class PageHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val imageView: osrsZoomableImageView = itemView.findViewById(R.id.osrs_media_viewer_image)
        val loadingView: ProgressBar = itemView.findViewById(R.id.osrs_media_viewer_loading)
        private var loadGeneration = 0
        private var originalReadyGeneration = -1
        private var thumbnailTarget: Target<Drawable>? = null
        private var originalTarget: Target<Drawable>? = null

        init {
            imageView.listener = object : osrsZoomableImageView.Listener {
                override fun onDismissDrag(progress: Float) {
                    onDismissDrag(progress)
                }

                override fun onDismissReleased(shouldDismiss: Boolean) {
                    onDismissReleased(shouldDismiss)
                }
            }
        }

        fun bind(item: osrsArticleMediaItem) {
            recycle()
            loadGeneration += 1
            val generation = loadGeneration
            originalReadyGeneration = -1
            loadingView.visibility = View.VISIBLE
            imageView.resetZoom()

            val options = osrsArticleMediaDecode.requestOptions()
            if (item.thumbnailUrl.isNotBlank() && item.thumbnailUrl != item.originalUrl) {
                thumbnailTarget = Glide.with(host)
                    .asDrawable()
                    .load(item.thumbnailUrl)
                    .apply(options)
                    .into(drawableTarget(generation, isOriginal = false))
            }
            originalTarget = Glide.with(host)
                .asDrawable()
                .load(item.originalUrl.ifBlank { item.thumbnailUrl })
                .apply(options)
                .into(drawableTarget(generation, isOriginal = true))
        }

        fun recycle() {
            val requestManager = runCatching { Glide.with(host) }.getOrNull()
            thumbnailTarget?.let { target -> requestManager?.clear(target) }
            originalTarget?.let { target -> requestManager?.clear(target) }
            thumbnailTarget = null
            originalTarget = null
        }

        private fun drawableTarget(generation: Int, isOriginal: Boolean): CustomTarget<Drawable> {
            return object : CustomTarget<Drawable>(Target.SIZE_ORIGINAL, Target.SIZE_ORIGINAL) {
                override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                    if (generation != loadGeneration) {
                        return
                    }
                    if (!isOriginal && originalReadyGeneration == generation) {
                        return
                    }
                    val adopted = osrsArticleMediaDecode.adopt(resource, itemView.resources)
                    imageView.setImageDrawable(adopted)
                    if (isOriginal) {
                        originalReadyGeneration = generation
                        loadingView.visibility = View.GONE
                    }
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    // Keep the on-screen bitmap until a newer generation replaces it.
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    if (isOriginal && generation == loadGeneration) {
                        loadingView.visibility = View.GONE
                    }
                }
            }
        }
    }
}
