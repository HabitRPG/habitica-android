package com.habitrpg.android.habitica.ui.views.promo

import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.databinding.PromoMenuBinding
import com.habitrpg.common.habitica.extensions.dpToPx
import com.habitrpg.common.habitica.extensions.layoutInflater

class PromoMenuView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : RelativeLayout(context, attrs, defStyleAttr) {
        var canClose: Boolean = false
            set(value) {
                field = value
                binding.closeButton.visibility = if (value) VISIBLE else GONE
            }
        var binding: PromoMenuBinding = PromoMenuBinding.inflate(context.layoutInflater, this)

        init {
            setPadding(16.dpToPx(context), 3.dpToPx(context), 16.dpToPx(context), 14.dpToPx(context))
            binding.card.outlineProvider =
                object : ViewOutlineProvider() {
                    override fun getOutline(
                        view: View,
                        outline: Outline,
                    ) {
                        outline.setRoundRect(0, 0, view.width, view.height, 20.dpToPx(view.context).toFloat())
                    }
                }
            binding.card.clipToOutline = true
            binding.closeButton.background.alpha = (0.3 * 255).toInt()
        }

        fun reset() {
            canClose = false
            binding.durationView.visibility = GONE
            setTitleImage(null)
            setTitleText(null)
            setSpacing(18, 6, 12, 12)
            binding.descriptionView.setTextColor(ContextCompat.getColor(context, R.color.white))
            binding.descriptionView.textSize = 14f
            binding.button.background.alpha = 255
        }

        fun setSpacing(
            topPadding: Int,
            textGap: Int,
            buttonGap: Int,
            bottomPadding: Int,
        ) {
            binding.contentWrapper.updatePadding(top = topPadding.dpToPx(context), bottom = bottomPadding.dpToPx(context))
            for (view in listOf(binding.durationView, binding.titleImageView, binding.titleTextView)) {
                view.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = textGap.dpToPx(context) }
            }
            binding.button.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = buttonGap.dpToPx(context) }
        }

        fun setCardBackground(color: Int) {
            binding.card.setBackgroundColor(color)
        }

        fun setCardBackground(drawable: Drawable?) {
            binding.card.background = drawable
        }

        fun setDuration(
            duration: String?,
            color: Int,
        ) {
            setText(binding.durationView, duration)
            binding.durationView.setTextColor(color)
        }

        fun setTitleText(title: String?) {
            setText(binding.titleTextView, title)
        }

        fun setSubtitleText(subtitle: String?) {
            setText(binding.descriptionView, subtitle)
        }

        fun setTitleImage(title: Drawable?) {
            setImage(binding.titleImageView, title)
        }

        fun setDecoration(
            leftDrawable: Drawable?,
            rightDrawable: Drawable?,
        ) {
            binding.leftImageView.setImageDrawable(leftDrawable)
            binding.rightImageView.setImageDrawable(rightDrawable)
        }

        private fun setImage(
            view: ImageView,
            drawable: Drawable?,
        ) {
            if (drawable != null) {
                view.setImageDrawable(drawable)
                view.visibility = VISIBLE
            } else {
                view.visibility = GONE
            }
        }

        private fun setText(
            view: TextView,
            text: String?,
        ) {
            if (text != null) {
                view.text = text
                view.visibility = VISIBLE
            } else {
                view.visibility = GONE
            }
        }
    }
