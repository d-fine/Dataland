package org.dataland.datalandspecificationservice

import com.fasterxml.jackson.databind.JsonNode
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies that every data point type of the PCAF framework is also a data point type of the SFDR framework, so that
 * PCAF datasets can be completely assembled from SFDR data.
 */
class PcafCoveredBySfdrTest {
    private val specificationsPath = "/specifications"

    private fun readSpecification(relativePath: String): JsonNode? =
        javaClass.getResourceAsStream("$specificationsPath/$relativePath")?.use { defaultObjectMapper.readTree(it) }

    private fun collectDataPointTypeIds(schemaNode: JsonNode): Set<String> =
        if (schemaNode.isObject) {
            schemaNode.properties().flatMap { collectDataPointTypeIds(it.value) }.toSet()
        } else {
            setOf(schemaNode.asText())
        }

    private fun dataPointTypeIdsOfFramework(framework: String): Set<String> {
        val frameworkSpecification = readSpecification("frameworks/$framework.json")
        assertNotNull(frameworkSpecification, "Framework specification '$framework' not found.")
        return collectDataPointTypeIds(frameworkSpecification!!["schema"])
    }

    @Test
    fun `check that the PCAF framework contains data point types`() {
        assertTrue(dataPointTypeIdsOfFramework("pcaf").isNotEmpty(), "The PCAF framework schema contains no data point types.")
    }

    @Test
    fun `check that all PCAF data point types are also SFDR data point types`() {
        val missingInSfdr = dataPointTypeIdsOfFramework("pcaf") - dataPointTypeIdsOfFramework("sfdr")
        assertTrue(
            missingInSfdr.isEmpty(),
            "The following PCAF data point types are not part of the SFDR framework: ${missingInSfdr.sorted()}",
        )
    }

    @Test
    fun `check that all PCAF data point types are owned by both PCAF and SFDR`() {
        val violations =
            dataPointTypeIdsOfFramework("pcaf").sorted().mapNotNull { dataPointTypeId ->
                val specification =
                    readSpecification("dataPointTypes/$dataPointTypeId.json")
                        ?: return@mapNotNull "$dataPointTypeId: specification file not found"
                val owners = specification["frameworkOwnership"]?.map { it.asText() }?.toSet() ?: emptySet()
                if (owners.containsAll(setOf("pcaf", "sfdr"))) null else "$dataPointTypeId: owned by $owners"
            }
        assertTrue(violations.isEmpty(), "Data point types not owned by both PCAF and SFDR:\n${violations.joinToString("\n")}")
    }
}
