package com.gross.aidreamcommunicator.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.gross.aidreamcommunicator.databinding.FragmentWebmcpBinding
import com.gross.aidreamcommunicator.network.NavigatorRpc
import com.gross.aidreamcommunicator.webmcp.ManifestFetcher
import com.gross.aidreamcommunicator.webmcp.WebMcpBridge
import com.gross.aidreamcommunicator.webmcp.core.ActionPolicy
import com.gross.aidreamcommunicator.webmcp.core.ParamSpec
import com.gross.aidreamcommunicator.webmcp.core.ParamValidator
import com.gross.aidreamcommunicator.webmcp.core.PayloadBuilder
import com.gross.aidreamcommunicator.webmcp.core.UrlInput
import com.gross.aidreamcommunicator.webmcp.core.WebAction
import org.json.JSONObject

/**
 * WebMCP Actions pane: discovers the current page's actions (in-page bridge
 * scan, then the origin's site manifest, then the fallback catalogue),
 * inspects them, fills parameters, and runs them in the browser tab.
 * Engine ported from ai_navigator_android; UI adapted to this app's tabs.
 */
class WebMcpActionsFragment : Fragment() {
    /** Set by MainActivity. */
    var browser: BrowserFragment? = null
    var onShowBrowser: (() -> Unit)? = null

    companion object {
        const val FALLBACK_MANIFEST_URL = "https://jazz.clonesvr.com/.well-known/mcp.json"
        var fallbackEnabled = true
    }

    private var _binding: FragmentWebmcpBinding? = null
    private val binding get() = _binding!!
    private val manifests = ManifestFetcher()
    private val adapter = ActionAdapter { showDetail(it) }
    private val paramViews = linkedMapOf<String, View>()
    private val actions = mutableListOf<WebAction>()
    private var selected: WebAction? = null
    private var generation = 0
    private var running = false
    private var loadedOnce = false

    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _binding = FragmentWebmcpBinding.inflate(inflater, c, false)
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        binding.btnRefresh.setOnClickListener { refresh(true) }
        binding.btnBack.setOnClickListener { showList() }
        binding.btnPreview.setOnClickListener { preview() }
        binding.btnRun.setOnClickListener { run() }
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        if (!loadedOnce) {
            loadedOnce = true
            refresh(false)
        }
    }

    override fun onDestroyView() {
        generation++ // drop stale async callbacks
        manifests.shutdown()
        super.onDestroyView()
        _binding = null
    }

    // ---- discovery ----

    private fun refresh(force: Boolean) {
        val gen = ++generation
        val b = browser
        val pageUrl = b?.currentWebUrl()
        if (b == null || !b.isViewReady() || pageUrl.isNullOrEmpty()) {
            setStatus("Open a page in the Browser tab first, then refresh.")
            return
        }
        setStatus("Scanning the page for WebMCP actions…")
        b.webMcpScan(WebMcpBridge.JsonCallback { scan ->
            if (gen != generation || _binding == null) return@JsonCallback
            val found = WebAction.fromScan(scan).toMutableList()
            val origin = UrlInput.originOf(pageUrl)
            if (origin.isEmpty()) {
                finishRefresh(found, "")
                return@JsonCallback
            }
            setStatus("Checking $origin for a site manifest…")
            val manifestUrl = "$origin/.well-known/mcp.json"
            manifests.fetch(manifestUrl, force, ManifestFetcher.Callback { site ->
                if (gen != generation || _binding == null) return@Callback
                val note: String
                if (site.manifest != null) {
                    val siteActions = WebAction.fromManifest(site.manifest, manifestUrl, WebAction.SRC_SITE_MANIFEST)
                    found.addAll(siteActions)
                    note = "Site manifest: ${siteActions.size} action(s) from $manifestUrl"
                } else {
                    note = "No site manifest at $manifestUrl (${site.error})"
                }
                if (found.isEmpty() && fallbackEnabled) {
                    fetchFallback(gen, found, note)
                } else {
                    finishRefresh(found, note)
                }
            })
        })
    }

    private fun fetchFallback(gen: Int, found: MutableList<WebAction>, siteNote: String) {
        try {
            NavigatorRpc.validateFetchUrl(FALLBACK_MANIFEST_URL)
        } catch (e: Exception) {
            finishRefresh(found, "$siteNote\nFallback blocked (${e.message})")
            return
        }
        manifests.fetch(FALLBACK_MANIFEST_URL, false, ManifestFetcher.Callback { fb ->
            if (gen != generation || _binding == null) return@Callback
            val fbNote: String
            if (fb.manifest != null) {
                found.addAll(WebAction.fromManifest(fb.manifest, FALLBACK_MANIFEST_URL, WebAction.SRC_FALLBACK_MANIFEST))
                fbNote = "Showing the fallback catalogue: $FALLBACK_MANIFEST_URL"
            } else {
                fbNote = "Fallback catalogue unavailable (${fb.error})"
            }
            finishRefresh(found, "$siteNote\n$fbNote")
        })
    }

    private fun finishRefresh(found: List<WebAction>, note: String) {
        actions.clear()
        actions.addAll(found)
        selected = null
        adapter.submitList(found.toList())
        val head = if (found.isEmpty()) "No WebMCP actions found." else "Loaded ${found.size} WebMCP action(s)."
        setStatus(if (note.isEmpty()) head else "$head\n$note")
    }

    // ---- detail ----

    private fun showList() {
        binding.listPage.visibility = View.VISIBLE
        binding.detailPage.visibility = View.GONE
    }

    private fun showDetail(action: WebAction) {
        selected = action
        binding.listPage.visibility = View.GONE
        binding.detailPage.visibility = View.VISIBLE
        binding.detailName.text = action.name
        val meta = StringBuilder(WebAction.sourceLabel(action.source))
            .append(" · ").append(action.method)
        if (action.selector.isNotEmpty()) meta.append("\n").append(action.selector)
        if (action.homepage.isNotEmpty()) meta.append("\n").append(action.homepage)
        binding.detailDesc.text = action.description.ifEmpty { meta.toString() }.let {
            if (action.description.isEmpty()) it else "${action.description}\n$meta"
        }
        val decision = ActionPolicy.evaluate(action, false)
        binding.detailPolicy.text = "${decision.category} · ${if (decision.allowed) "allowed" else "blocked"}: ${decision.reason}"
        buildParamForm(action)
        showOutput("Output", "", true)
    }

    private fun buildParamForm(action: WebAction) {
        binding.detailParams.removeAllViews()
        paramViews.clear()
        for (spec in action.params()) {
            binding.detailParams.addView(label("${spec.name}${if (spec.required) " *" else ""}", spec.description))
            val view: View = when {
                spec.hasEnum() -> enumSpinner(spec)
                spec.type == "boolean" -> CheckBox(requireContext()).apply {
                    isChecked = spec.defaultValue == "true"
                }
                else -> EditText(requireContext()).apply {
                    setText(spec.defaultValue ?: "")
                    hint = spec.type
                }
            }
            paramViews[spec.name] = view
            binding.detailParams.addView(view)
        }
    }

    private fun enumSpinner(spec: ParamSpec): Spinner {
        val spinner = Spinner(requireContext())
        val items = spec.enumValues.indices.map { spec.labelFor(it) }
        spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, items).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val def = spec.enumValues.indexOf(spec.defaultValue)
        if (def >= 0) spinner.setSelection(def)
        return spinner
    }

    private fun label(title: String, sub: String): TextView {
        return TextView(requireContext()).apply {
            text = if (sub.isEmpty()) title else "$title — $sub"
            textSize = 14f
            setPadding(0, 12, 0, 4)
        }
    }

    private fun collectParams(): Map<String, String> {
        val out = linkedMapOf<String, String>()
        for ((name, view) in paramViews) {
            out[name] = when (view) {
                is CheckBox -> view.isChecked.toString()
                is Spinner -> {
                    val spec = selected?.params()?.firstOrNull { it.name == name }
                    val idx = view.selectedItemPosition
                    spec?.enumValues?.getOrNull(idx) ?: ""
                }
                is EditText -> view.text.toString()
                else -> ""
            }
        }
        return out
    }

    // ---- preview / run ----

    private fun buildPayload(): JSONObject? {
        val action = selected ?: return null
        val decision = ActionPolicy.evaluate(action, false)
        val validated = ParamValidator.validate(action, collectParams())
        if (decision.allowed && !validated.ok) {
            showOutput("Not runnable", validated.toErrorPayload().toString(2), false)
            return null
        }
        val payload = PayloadBuilder.build(action, validated.args, decision)
        if (!decision.allowed) {
            showOutput("Blocked by policy", payload.toString(2), false)
            return null
        }
        return payload
    }

    private fun preview() {
        val payload = buildPayload() ?: return
        showOutput("Payload preview (nothing was executed)", payload.toString(2), true)
    }

    private fun run() {
        if (running) return
        val action = selected ?: return
        val payload = buildPayload() ?: return
        val decision = ActionPolicy.evaluate(action, false)
        if (WebAction.METHOD_FORM == action.method) {
            AlertDialog.Builder(requireContext())
                .setTitle("Run ${action.name}?")
                .setMessage(confirmText(action, payload, decision) + "\n\nSubmitting sends the form to:\n" + action.url)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Fill only") { _, _ -> execute(action, payload, false) }
                .setPositiveButton("Fill & submit") { _, _ -> execute(action, payload, true) }
                .show()
        } else if (decision.confirm) {
            AlertDialog.Builder(requireContext())
                .setTitle("Run ${action.name}?")
                .setMessage(confirmText(action, payload, decision))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Run") { _, _ -> execute(action, payload, false) }
                .show()
        } else {
            execute(action, payload, false)
        }
    }

    private fun confirmText(action: WebAction, payload: JSONObject, decision: ActionPolicy.Decision): String {
        val sb = StringBuilder(action.description.ifEmpty { action.name })
        sb.append("\n\n").append(decision.reason)
        if (action.fromSiteCatalogue() && action.homepage.isNotEmpty()) {
            val current = browser?.currentWebUrl() ?: ""
            if (!UrlInput.isOnHomepage(current, action.homepage)) {
                sb.append("\n\nThe browser will first navigate to:\n").append(action.homepage)
            }
        }
        val args = if (action.isManifestStyle) payload.opt("value")?.toString() else payload.optJSONObject("arguments")?.toString()
        if (!args.isNullOrEmpty() && args != "null" && args != "{}") sb.append("\n\nValue: ").append(args)
        return sb.toString()
    }

    private fun execute(action: WebAction, payload: JSONObject, submitForm: Boolean) {
        val b = browser
        if (b == null || !b.isViewReady()) {
            Toast.makeText(requireContext(), "Browser not ready", Toast.LENGTH_SHORT).show()
            return
        }
        running = true
        setRunEnabled(false)
        showOutput("Running…", payload.toString(2), true)
        onShowBrowser?.invoke()
        val done = WebMcpBridge.JsonCallback { result ->
            if (_binding == null) return@JsonCallback
            running = false
            setRunEnabled(true)
            val merged = JSONObject(payload.toString())
            merged.put("webview_execution", result ?: JSONObject.NULL)
            val resultObj = result?.optJSONObject("result")
            val ok = result != null && result.optBoolean("ok", false) &&
                (resultObj == null || resultObj.optBoolean("ok", true))
            showOutput(if (ok) "Executed in the browser tab" else "Execution failed", merged.toString(2), ok)
        }
        val args = payload.optJSONObject("arguments")
        when (action.method) {
            WebAction.METHOD_TOOL -> b.webMcpInvokeTool(action.name, args ?: JSONObject(), done)
            WebAction.METHOD_FORM -> b.webMcpInvokeForm(action.formIndex, action.name, args ?: JSONObject(), submitForm, done)
            else -> runDomWithNav(b, action, payload, done, true)
        }
    }

    /** Manifest-style execution with homepage pre-navigation + homepage retry. */
    private fun runDomWithNav(
        b: BrowserFragment, action: WebAction, payload: JSONObject,
        done: WebMcpBridge.JsonCallback, mayNavigate: Boolean
    ) {
        val homepage = action.homepage
        val catalogue = action.fromSiteCatalogue() && UrlInput.isLoadable(homepage)
        val current = b.currentWebUrl() ?: ""
        if (catalogue && mayNavigate && !UrlInput.isOnHomepage(current, homepage)) {
            b.navigateThen(homepage) { runDomWithNav(b, action, payload, done, false) }
            return
        }
        val canRetry = catalogue && mayNavigate && !sameUrl(current, homepage)
        b.webMcpRunDom(payload, WebMcpBridge.JsonCallback { result ->
            if (canRetry && result != null && "selector_not_found" == result.optString("error")) {
                b.navigateThen(homepage) { runDomWithNav(b, action, payload, done, false) }
                return@JsonCallback
            }
            done.onResult(result)
        })
    }

    private fun sameUrl(a: String, b: String): Boolean {
        fun strip(u: String) = if (u.endsWith("/")) u.dropLast(1) else u
        return strip(a) == strip(b)
    }

    private fun showOutput(label: String, text: String, ok: Boolean) {
        binding.detailOutputLabel.text = label
        binding.detailOutput.text = text
    }

    private fun setStatus(text: String) {
        binding.status.text = text
    }

    private fun setRunEnabled(enabled: Boolean) {
        binding.btnRun.isEnabled = enabled
        binding.btnPreview.isEnabled = enabled
        binding.btnRun.text = if (enabled) "Run" else "Running…"
    }

    private class ActionAdapter(
        private val onClick: (WebAction) -> Unit
    ) : ListAdapter<WebAction, ActionAdapter.VH>(DIFF) {
        companion object {
            val DIFF = object : DiffUtil.ItemCallback<WebAction>() {
                override fun areItemsTheSame(a: WebAction, b: WebAction) = a.id() == b.id()
                override fun areContentsTheSame(a: WebAction, b: WebAction): Boolean =
                    a.name == b.name && a.method == b.method && a.description == b.description &&
                        a.source == b.source && a.selector == b.selector
            }
        }
        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(android.R.id.text1)
            val sub: TextView = v.findViewById(android.R.id.text2)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val v = LayoutInflater.from(p.context).inflate(android.R.layout.simple_list_item_2, p, false)
            return VH(v)
        }
        override fun onBindViewHolder(h: VH, pos: Int) {
            val a = getItem(pos)
            h.title.text = "${a.name} [${a.method}]"
            h.sub.text = "${WebAction.sourceLabel(a.source)} · ${a.declaredRisk.ifEmpty { ActionPolicy.classify(a) }}"
            h.itemView.setOnClickListener { onClick(a) }
        }
    }
}
