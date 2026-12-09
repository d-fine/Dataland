package org.dataland.datalandcompanyservice.utils

import com.openai.models.responses.ResponseCreateParams
import com.openai.models.responses.WebSearchPreviewTool
import com.openai.models.responses.WebSearchTool

/**
 * Adds the hosted web search tool of the Responses API (executed by Azure) to requests.
 */
object WebSearchToolUtils {
    const val WEB_SEARCH_TOOL_TYPE_NONE = "none"
    const val WEB_SEARCH_PREVIEW_TOOL_TYPE = "web_search_preview"

    /**
     * Returns true if the configured tool type enables web search.
     * @param type the configured type: "web_search", "web_search_preview", "none" or blank
     */
    fun isEnabled(type: String): Boolean = type.trim().let { it.isNotEmpty() && it != WEB_SEARCH_TOOL_TYPE_NONE }

    /**
     * Adds the web search tool. Its type is configurable, because the supported type depends on the Azure OpenAI
     * deployment ("web_search" or "web_search_preview"); "none" or blank adds nothing.
     * @param builder the request builder
     * @param type the configured tool type
     */
    fun addWebSearchTool(
        builder: ResponseCreateParams.Builder,
        type: String,
    ) {
        when (val trimmed = type.trim()) {
            "", WEB_SEARCH_TOOL_TYPE_NONE -> {
                Unit
            }

            WEB_SEARCH_PREVIEW_TOOL_TYPE -> {
                builder.addTool(WebSearchPreviewTool.builder().type(WebSearchPreviewTool.Type.WEB_SEARCH_PREVIEW).build())
            }

            else -> {
                builder.addTool(WebSearchTool.builder().type(WebSearchTool.Type.of(trimmed)).build())
            }
        }
    }
}
