package org.dataland.datalandbackend.services.dataPoints

import org.dataland.datalandbackend.model.datapoints.ExtendedDataPoint
import org.dataland.datalandbackend.model.datapoints.UploadedDataPoint
import org.dataland.datalandbackend.model.enums.data.QualityOptions
import org.dataland.datalandbackend.services.datapoints.DataPointConversion
import org.dataland.datalandbackend.utils.SOURCE_FRAMEWORK_ID
import org.dataland.datalandbackend.utils.SOURCE_FRAMEWORK_NAME
import org.dataland.datalandbackend.utils.createCommentSourceFrameworksByType
import org.dataland.datalandbackend.utils.createCommentSpecs
import org.dataland.datalandbackend.utils.createDummyUploadedDataPoint
import org.dataland.datalandbackend.utils.createFrameworkSpecification
import org.dataland.datalandbackend.utils.sourceBlock
import org.dataland.datalandbackend.utils.sourcesSection
import org.dataland.datalandbackendutils.model.DataPointType
import org.dataland.specificationservice.openApiClient.model.DataPointTypeSpecification
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.stream.Stream

class DataPointConversionCreateCommentTest {
    private val sourceFrameworkName = SOURCE_FRAMEWORK_NAME

    companion object {
        const val ORIGINAL_COMMENT = "Original source comment"
        const val DATA_POINT_WAS_MAPPED_COMMENT = "This data point was mapped from the following source: [1]\n\n***\n\n"
        const val INPUT_HEADER_COMMENT = "[1] Input1\n"

        @JvmStatic
        fun provideComments(): Stream<Arguments> =
            Stream.of(
                binaryCommentArguments(DataPointConversion.SUM, "[1] + [2]"),
                binaryCommentArguments(DataPointConversion.DIVISION, "[1] / [2]"),
                binaryCommentArguments(DataPointConversion.DIVISION_BY_PERCENT, "100 * [1] / [2]"),
                Arguments.of(
                    listOf(createDummyUploadedDataPoint("type1")),
                    createCommentSpecs(),
                    listOf(commentFirstDataPoint()),
                    DataPointConversion.IDENTITY,
                    identityComment(sourceBlock(1, "Input1", ORIGINAL_COMMENT)),
                ),
            )

        private fun commentFirstDataPoint() =
            ExtendedDataPoint(
                value = BigDecimal.ONE,
                quality = QualityOptions.Incomplete,
                comment = ORIGINAL_COMMENT,
            )

        private fun commentSecondDataPoint() = ExtendedDataPoint(value = BigDecimal.TEN, quality = QualityOptions.Reported)

        private fun binaryCommentArguments(
            conversion: DataPointConversion,
            formula: String,
        ): Arguments =
            Arguments.of(
                listOf(createDummyUploadedDataPoint("type1"), createDummyUploadedDataPoint("type2")),
                createCommentSpecs(),
                listOf(commentFirstDataPoint(), commentSecondDataPoint()),
                conversion,
                calculationComment(
                    formula,
                    sourceBlock(1, "Input1", ORIGINAL_COMMENT),
                    sourceBlock(2, "Input2"),
                ),
            )

        @JvmStatic
        fun provideSourceCommentQualityOptions(): Stream<Arguments> =
            Stream.of(
                Arguments.of(QualityOptions.Estimated, "Estimated source comment"),
                Arguments.of(QualityOptions.Incomplete, "Incomplete source comment"),
                Arguments.of(QualityOptions.NoDataFound, "NoDataFound source comment"),
                Arguments.of(null, "Null quality source comment"),
            )

        private fun calculationComment(
            formula: String,
            vararg sourceBlocks: String,
        ): String =
            "This data point was calculated using the following formula: $formula\n\n***\n\n" +
                sourcesSection(*sourceBlocks)

        private fun identityComment(vararg sourceBlocks: String): String =
            DATA_POINT_WAS_MAPPED_COMMENT +
                sourcesSection(*sourceBlocks)
    }

    @ParameterizedTest
    @MethodSource("provideComments")
    fun `check that creation of comments works as expected`(
        inputs: Collection<UploadedDataPoint>,
        specs: Map<DataPointType, DataPointTypeSpecification>,
        dataPoints: Collection<ExtendedDataPoint<*>>,
        conversion: DataPointConversion,
        expected: String,
    ) {
        assertEquals(
            expected,
            conversion.createComment(inputs, specs, dataPoints, createCommentSourceFrameworksByType()),
        )
    }

    @Test
    fun `check that source section uses the framework name for each source type`() {
        val input1 = createDummyUploadedDataPoint("type1")
        val input2 = createDummyUploadedDataPoint("type2")
        val dataPoints =
            listOf(
                ExtendedDataPoint(value = BigDecimal.ONE, quality = QualityOptions.Reported),
                ExtendedDataPoint(value = BigDecimal.TEN, quality = QualityOptions.Reported),
            )
        val sourceFrameworksByType =
            mapOf(
                "type1" to listOf(createFrameworkSpecification("first-framework", "First Framework")),
                "type2" to listOf(createFrameworkSpecification("second-framework", "Second Framework")),
            )

        val comment =
            DataPointConversion.SUM.createComment(
                listOf(input1, input2),
                createCommentSpecs(),
                dataPoints,
                sourceFrameworksByType,
            )

        assertEquals(
            calculationComment(
                "[1] + [2]",
                sourceBlock(1, "Input1", frameworkName = "First Framework"),
                sourceBlock(2, "Input2", frameworkName = "Second Framework"),
            ),
            comment,
        )
    }

    @Test
    fun `check that unknown framework is used when source type has no framework name`() {
        val input = createDummyUploadedDataPoint("type1")
        val dataPoint = ExtendedDataPoint(value = BigDecimal.ONE, quality = QualityOptions.Reported)
        val comment =
            DataPointConversion.IDENTITY.createComment(
                listOf(input),
                createCommentSpecs(),
                listOf(dataPoint),
                emptyMap(),
            )

        assertEquals(
            identityComment(sourceBlock(1, "Input1", frameworkName = "Unknown")),
            comment,
        )
    }

    @ParameterizedTest
    @MethodSource("provideSourceCommentQualityOptions")
    fun `check that source comments are appended for non reported and non audited quality options`(
        quality: QualityOptions?,
        sourceComment: String,
    ) {
        val input = createDummyUploadedDataPoint("type1")
        val dataPoint = ExtendedDataPoint(value = BigDecimal.ONE, quality = quality, comment = sourceComment)
        val comment =
            DataPointConversion.IDENTITY.createComment(
                listOf(input),
                createCommentSpecs(),
                listOf(dataPoint),
                mapOf("type1" to listOf(createFrameworkSpecification(SOURCE_FRAMEWORK_ID, sourceFrameworkName))),
            )

        assertEquals(
            DATA_POINT_WAS_MAPPED_COMMENT +
                INPUT_HEADER_COMMENT +
                "+ Framework: $sourceFrameworkName\n" +
                "+ Comment: $sourceComment",
            comment,
        )
    }

    @ParameterizedTest
    @EnumSource(value = QualityOptions::class, names = ["Reported", "Audited"])
    fun `check that source comments are omitted for reported and audited data points`(quality: QualityOptions) {
        val input = createDummyUploadedDataPoint("type1")
        val dataPoint =
            ExtendedDataPoint(value = BigDecimal.ONE, quality = quality, comment = "$quality source comment")
        val comment =
            DataPointConversion.IDENTITY.createComment(
                listOf(input),
                createCommentSpecs(),
                listOf(dataPoint),
                mapOf("type1" to listOf(createFrameworkSpecification(SOURCE_FRAMEWORK_ID, sourceFrameworkName))),
            )

        assertEquals(
            DATA_POINT_WAS_MAPPED_COMMENT +
                INPUT_HEADER_COMMENT +
                "+ Framework: $sourceFrameworkName",
            comment,
        )
    }

    @Test
    fun `check that source comment placeholder is used for non reported data points without comments`() {
        val input = createDummyUploadedDataPoint("type1")
        val dataPoint = ExtendedDataPoint(value = BigDecimal.ONE, quality = QualityOptions.Estimated, comment = " ")
        val comment =
            DataPointConversion.IDENTITY.createComment(
                listOf(input),
                createCommentSpecs(),
                listOf(dataPoint),
                mapOf("type1" to listOf(createFrameworkSpecification(SOURCE_FRAMEWORK_ID, sourceFrameworkName))),
            )

        assertEquals(
            DATA_POINT_WAS_MAPPED_COMMENT +
                INPUT_HEADER_COMMENT +
                "+ Framework: $sourceFrameworkName\n" +
                "+ Comment: none",
            comment,
        )
    }
}
