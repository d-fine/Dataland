package org.dataland.datalandcompanyservice.configurations

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Provides the executor that runs the proxy searches of a batch in parallel.
 */
@Configuration
class ProxySearchExecutorConfiguration {
    companion object {
        const val PROXY_SEARCH_EXECUTOR = "proxySearchExecutor"
    }

    /**
     * Creates an executor that starts one virtual thread per proxy search. Virtual threads are cheap while waiting for
     * Azure OpenAI, so thousands of searches can wait concurrently; the actual concurrency is limited by
     * [org.dataland.datalandcompanyservice.services.LlmCallLimiter] and
     * [org.dataland.datalandcompanyservice.services.BackendCallLimiter].
     * On shutdown, running searches are interrupted instead of awaited. Results that were already found are stored,
     * and the unacknowledged batch message is redelivered.
     */
    @Bean(PROXY_SEARCH_EXECUTOR, destroyMethod = "shutdownNow")
    fun proxySearchExecutor(): ExecutorService = Executors.newVirtualThreadPerTaskExecutor()
}
