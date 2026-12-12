/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.feature.contextmenu

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.PointF
import android.os.Bundle
import android.text.Html
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import androidx.annotation.VisibleForTesting
import androidx.appcompat.widget.AppCompatTextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.CHAIN_PACKED
import androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
import androidx.core.graphics.drawable.toDrawable
import androidx.core.text.HtmlCompat
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.textview.MaterialTextView
import mozilla.components.browser.state.state.SessionState

private const val EXPANDED_TITLE_MAX_LINES = 15
private const val KEY_TITLE = "title"
private const val KEY_SESSION_ID = "session_id"
private const val KEY_IDS = "ids"
private const val KEY_LABELS = "labels"
private const val KEY_ADDITIONAL_NOTE = "additional_note"
private const val KEY_ANCHOR_X = "anchor_x"
private const val KEY_ANCHOR_Y = "anchor_y"

/** [DialogFragment] implementation to display the context menu as a compact floating popup near the pressed point. */
class ContextMenuFragment : DialogFragment() {
    internal var feature: ContextMenuFeature? = null

    @VisibleForTesting
    internal val itemIds: List<String> by lazy {
        requireArguments().getStringArrayList(KEY_IDS)!!
    }

    @VisibleForTesting
    internal val itemLabels: List<String> by lazy {
        requireArguments().getStringArrayList(KEY_LABELS)!!
    }

    @VisibleForTesting
    internal val sessionId: String by lazy {
        requireArguments().getString(KEY_SESSION_ID)!!
    }

    @VisibleForTesting
    internal val title: String by lazy {
        requireArguments().getString(KEY_TITLE)!!
    }

    @VisibleForTesting
    internal val additionalNote: String? by lazy {
        requireArguments().getString(KEY_ADDITIONAL_NOTE)
    }

    @VisibleForTesting
    internal val anchorPoint: PointF? by lazy {
        val args = requireArguments()
        if (args.containsKey(KEY_ANCHOR_X) && args.containsKey(KEY_ANCHOR_Y)) {
            PointF(args.getFloat(KEY_ANCHOR_X), args.getFloat(KEY_ANCHOR_Y))
        } else {
            null
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        @SuppressLint("UseGetLayoutInflater") val inflater = LayoutInflater.from(context)

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val titleView = createDialogTitleView(inflater)
        val contentView = createDialogContentView(inflater)
        val cardView = createPopupCardView(context, titleView, contentView)

        val overlayContainer =
            ContextMenuPopupContainer(context, anchorPoint).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                setOnClickListener { dialog.cancel() }
                addView(cardView)
            }

        dialog.setContentView(overlayContainer)
        configureDialogWindow(dialog)
        return dialog
    }

    override fun onStart() {
        super.onStart()
        dialog?.let(::configureDialogWindow)
    }

    private fun configureDialogWindow(dialog: Dialog) {
        dialog.window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0f)
            setWindowAnimations(0)
            decorView.setPadding(0, 0, 0, 0)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    private fun createPopupCardView(
        context: Context,
        titleView: View,
        contentView: View,
    ): MaterialCardView {
        if (contentView.id == View.NO_ID) {
            contentView.id = View.generateViewId()
        }

        val innerLayout =
            ConstraintLayout(context).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                addView(
                    titleView,
                    ConstraintLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topToTop = PARENT_ID
                        startToStart = PARENT_ID
                        endToEnd = PARENT_ID
                        bottomToTop = contentView.id
                        verticalChainStyle = CHAIN_PACKED
                        verticalBias = 0f
                    },
                )
                addView(
                    contentView,
                    ConstraintLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        constrainedHeight = true
                        topToBottom = titleView.id
                        bottomToBottom = PARENT_ID
                        startToStart = PARENT_ID
                        endToEnd = PARENT_ID
                    },
                )
            }

        return MaterialCardView(context).apply {
            radius = context.resources.getDimension(R.dimen.mozac_feature_contextmenu_popup_corner_radius)
            cardElevation = context.resources.getDimension(R.dimen.mozac_feature_contextmenu_popup_elevation)
            useCompatPadding = false
            preventCornerOverlap = false
            isClickable = true
            setCardBackgroundColor(resolveSurfaceColor(context))
            resolveStrokeColor(context)?.let { color ->
                strokeWidth =
                    context.resources.getDimensionPixelSize(R.dimen.mozac_feature_contextmenu_popup_stroke_width)
                strokeColor = color
            }
            addView(innerLayout)
        }
    }

    private fun resolveSurfaceColor(context: Context): Int =
        MaterialColors.getColorOrNull(
            context,
            com.google.android.material.R.attr.colorSurfaceContainerHigh,
        ) ?: MaterialColors.getColorOrNull(
            context,
            android.R.attr.colorBackgroundFloating,
        ) ?: MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurface,
            Color.WHITE,
        )

    private fun resolveStrokeColor(context: Context): Int? =
        MaterialColors.getColorOrNull(
            context,
            com.google.android.material.R.attr.colorOutlineVariant,
        )

    @SuppressLint("InflateParams")
    internal fun createDialogTitleView(inflater: LayoutInflater): View {
        return inflater
            .inflate(
                R.layout.mozac_feature_contextmenu_title,
                null,
            )
            .findViewById<AppCompatTextView>(R.id.titleView)
            .apply {
                text = title

                setOnClickListener {
                    maxLines = EXPANDED_TITLE_MAX_LINES
                }
            }
    }

    @SuppressLint("InflateParams")
    internal fun createDialogContentView(inflater: LayoutInflater): View {
        val view = inflater.inflate(R.layout.mozac_feature_contextmenu_dialog, null)

        view.findViewById<RecyclerView>(R.id.recyclerView).apply {
            layoutManager = LinearLayoutManager(context, RecyclerView.VERTICAL, false)
            adapter = ContextMenuAdapter(this@ContextMenuFragment, inflater)
        }

        additionalNote?.let { value ->
            val additionalNoteView = view.findViewById<MaterialTextView>(R.id.additional_note)
            additionalNoteView.visibility = View.VISIBLE
            additionalNoteView.text = getSpannedValueOfString(value)
        }

        return view
    }

    private fun getSpannedValueOfString(value: String) = Html.fromHtml(value, HtmlCompat.FROM_HTML_MODE_LEGACY)

    internal fun onItemSelected(position: Int) {
        feature?.onMenuItemSelected(sessionId, itemIds[position])

        dismiss()
    }

    override fun onCancel(dialog: DialogInterface) {
        feature?.onMenuCancelled(sessionId)
    }

    companion object {
        /** Create a new [ContextMenuFragment]. */
        fun create(
            tab: SessionState,
            title: String,
            ids: List<String>,
            labels: List<String>,
            additionalNote: String?,
            anchor: PointF? = null,
        ): ContextMenuFragment {
            val arguments = Bundle()
            arguments.putString(KEY_TITLE, title)
            arguments.putStringArrayList(KEY_IDS, ArrayList(ids))
            arguments.putStringArrayList(KEY_LABELS, ArrayList(labels))
            arguments.putString(KEY_SESSION_ID, tab.id)
            arguments.putString(KEY_ADDITIONAL_NOTE, additionalNote)
            if (anchor != null) {
                arguments.putFloat(KEY_ANCHOR_X, anchor.x)
                arguments.putFloat(KEY_ANCHOR_Y, anchor.y)
            }

            val fragment = ContextMenuFragment()
            fragment.arguments = arguments
            return fragment
        }
    }
}

/** RecyclerView adapter for displaying the context menu. */
internal class ContextMenuAdapter(
    private val fragment: ContextMenuFragment,
    private val inflater: LayoutInflater,
) : RecyclerView.Adapter<ContextMenuViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, position: Int) =
        ContextMenuViewHolder(inflater.inflate(R.layout.mozac_feature_contextmenu_item, parent, false))

    override fun getItemCount(): Int = fragment.itemIds.size

    override fun onBindViewHolder(holder: ContextMenuViewHolder, position: Int) {
        val label = fragment.itemLabels[position]
        holder.labelView.text = label

        holder.itemView.setOnClickListener { fragment.onItemSelected(position) }
    }
}

/** View holder for a context menu item. */
internal class ContextMenuViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
    internal val labelView = itemView.findViewById<TextView>(R.id.labelView)
}
