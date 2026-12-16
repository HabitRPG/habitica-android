package com.habitrpg.android.habitica.ui.adapter

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.models.WorldStateEvent
import com.habitrpg.android.habitica.models.promotions.HabiticaPromotion
import com.habitrpg.android.habitica.ui.menu.HabiticaDrawerItem
import com.habitrpg.android.habitica.ui.viewHolders.ComposableViewHolder
import com.habitrpg.android.habitica.ui.views.promo.BirthdayBanner
import com.habitrpg.android.habitica.ui.views.promo.PromoMenuView
import com.habitrpg.android.habitica.ui.views.promo.PromoMenuViewHolder
import com.habitrpg.android.habitica.ui.views.promo.SubscriptionBuyGemsPromoView
import com.habitrpg.android.habitica.ui.views.promo.SubscriptionBuyGemsPromoViewHolder
import com.habitrpg.common.habitica.extensions.dpToPx
import com.habitrpg.common.habitica.extensions.getThemeColor
import com.habitrpg.common.habitica.extensions.inflate
import java.util.Date

class NavigationDrawerAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    internal val items: MutableList<HabiticaDrawerItem> = ArrayList()
    var selectedItem: Int? = null
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    var itemSelectedEvents: ((HabiticaDrawerItem) -> Unit)? = null
    var promoClosedSubject: ((String) -> Unit)? = null

    var activePromo: HabiticaPromotion? = null
    var currentEvent: WorldStateEvent? = null

    fun getItemWithIdentifier(identifier: String): HabiticaDrawerItem? = items.find { it.identifier == identifier }

    private fun getItemPosition(identifier: String): Int = items.indexOfFirst { it.identifier == identifier }

    fun updateItem(item: HabiticaDrawerItem) {
        val position = getItemPosition(item.identifier)
        items[position] = item
        notifyDataSetChanged()
    }

    fun updateItems(newItems: List<HabiticaDrawerItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        val drawerItem = getItem(position)
        when {
            getItemViewType(position) == 0 -> {
                val itemHolder = holder as? DrawerItemViewHolder
                itemHolder?.bind(drawerItem, drawerItem.transitionId == selectedItem)
                itemHolder?.itemView?.setOnClickListener { itemSelectedEvents?.invoke(drawerItem) }
            }

            getItemViewType(position) == 5 -> {
                activePromo?.let { promo ->
                    (holder as? PromoMenuViewHolder)?.bind(promo)
                    (holder as? PromoMenuViewHolder)?.promoView?.binding?.closeButton?.setOnClickListener {
                        promoClosedSubject?.invoke(promo.identifier)
                    }
                }
            }

            getItemViewType(position) == 6 -> {
                currentEvent?.end?.let {
                    (holder.itemView as? ComposeView)?.setContent {
                        if (it.before(Date())) {
                            return@setContent
                        }
                        BirthdayBanner(it)
                    }
                }
            }
        }
    }

    private fun getItem(position: Int) = items.filter { it.isVisible }[position]

    override fun getItemCount(): Int = items.count { it.isVisible }

    override fun getItemViewType(position: Int): Int =
        if (getItem(position).isHeader) {
            1
        } else {
            getItem(position).itemViewType ?: 0
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder =
        when (viewType) {
            2 -> {
                val itemView = SubscriptionBuyGemsPromoView(parent.context)
                itemView.layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        148.dpToPx(parent.context),
                    )
                SubscriptionBuyGemsPromoViewHolder(itemView)
            }

            5 -> {
                val promoView = PromoMenuView(parent.context)
                promoView.layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                PromoMenuViewHolder(promoView)
            }

            6 -> {
                ComposableViewHolder(ComposeView(parent.context))
            }

            1 -> {
                SectionHeaderViewHolder(parent.inflate(R.layout.drawer_main_section_header))
            }

            else -> {
                DrawerItemViewHolder(parent.inflate(R.layout.drawer_main_item))
            }
        }

    class DrawerItemViewHolder(
        itemView: View,
    ) : RecyclerView.ViewHolder(itemView) {
        private val iconView: ImageView? = itemView.findViewById(R.id.iconView)
        private val titleTextView: TextView? = itemView.findViewById(R.id.titleTextView)
        private val pillView: TextView? = itemView.findViewById(R.id.pillView)
        private val lockView: View? = itemView.findViewById(R.id.lockView)
        private val bubbleView: View? = itemView.findViewById(R.id.bubble_view)
        private val additionalInfoView: TextView? = itemView.findViewById(R.id.additionalInfoView)

        fun bind(
            drawerItem: HabiticaDrawerItem,
            isSelected: Boolean,
        ) {
            val context = itemView.context
            titleTextView?.text = drawerItem.text
            itemView.isSelected = isSelected
            itemView.isEnabled = drawerItem.isEnabled

            val icon = drawerItem.icon
            if (icon != null) {
                iconView?.setImageResource(icon)
            } else {
                iconView?.setImageDrawable(null)
            }
            iconView?.imageTintList =
                ColorStateList.valueOf(
                    context.getThemeColor(if (isSelected) R.attr.menuIconSelected else R.attr.menuIcon),
                )
            val alpha = if (drawerItem.isEnabled) 1f else 0.5f
            iconView?.alpha = alpha
            titleTextView?.alpha = alpha
            lockView?.isVisible = !drawerItem.isEnabled

            val pillText = drawerItem.pillText
            if (pillText != null) {
                pillView?.let { pillView ->
                    pillView.visibility = View.VISIBLE
                    pillView.text = pillText
                    val pillBackground = drawerItem.pillBackground
                    val horizontalPadding: Int
                    if (pillBackground != null) {
                        pillView.background = pillBackground.constantState?.newDrawable()?.mutate() ?: pillBackground
                        pillView.backgroundTintList = null
                        pillView.setTextColor(
                            drawerItem.pillTextColor?.let { ContextCompat.getColor(context, it) }
                                ?: context.getThemeColor(R.attr.menuPillText),
                        )
                        horizontalPadding = 13.5f.dpToPx(context).toInt()
                    } else {
                        pillView.setBackgroundResource(R.drawable.pill_bg_purple)
                        pillView.backgroundTintList = ColorStateList.valueOf(context.getThemeColor(R.attr.menuPillBackground))
                        pillView.setTextColor(context.getThemeColor(R.attr.menuPillText))
                        horizontalPadding = 12.dpToPx(context)
                    }
                    pillView.setPaddingRelative(horizontalPadding, 0, horizontalPadding, 0)
                }
            } else {
                pillView?.visibility = View.GONE
            }
            if (drawerItem.subtitle != null) {
                additionalInfoView?.text = drawerItem.subtitle
                additionalInfoView?.visibility = View.VISIBLE
            } else {
                additionalInfoView?.visibility = View.GONE
            }
            bubbleView?.visibility = if (drawerItem.showBubble) View.VISIBLE else View.GONE
        }
    }

    class SectionHeaderViewHolder(
        itemView: View,
    ) : RecyclerView.ViewHolder(itemView)
}
