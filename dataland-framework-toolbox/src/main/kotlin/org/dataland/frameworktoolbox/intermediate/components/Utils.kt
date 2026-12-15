package org.dataland.frameworktoolbox.intermediate.components

import org.dataland.frameworktoolbox.intermediate.datapoints.DocumentSupport
import org.dataland.frameworktoolbox.specific.uploadconfig.elements.UploadCategoryBuilder
import org.dataland.frameworktoolbox.specific.uploadconfig.elements.UploadCellConfigBuilder
import org.dataland.frameworktoolbox.specific.uploadconfig.functional.FrameworkUploadOptions
import org.dataland.frameworktoolbox.specific.viewconfig.elements.SectionConfigBuilder
import org.dataland.frameworktoolbox.specific.viewconfig.functional.FrameworkDisplayValueByDataPointLambda
import org.dataland.frameworktoolbox.specific.viewconfig.functional.FrameworkDisplayValueLambda

/**
 * Add a cell to the section with configuration shared between components
 * and a component-specific value-getter
 */
fun SectionConfigBuilder.addStandardCellWithValueGetterFactory(
    component: ComponentBase,
    valueGetter: FrameworkDisplayValueLambda,
    valueGetterByDataPoint: FrameworkDisplayValueByDataPointLambda? = null,
) {
    addCell(
        label =
            component.label ?: throw IllegalStateException(
                "You must specify a label for ${component.identifier} to generate a view configuration",
            ),
        explanation = component.viewPageExplanation ?: component.uploadPageExplanation,
        shouldDisplay = component.availableIf.toFrameworkBooleanLambda(),
        valueGetter = valueGetter,
        valueGetterByDataPoint = valueGetterByDataPoint,
        uploadComponentName = component.getUploadComponentName(),
        dataPointTypeId = component.dataPointTypeId ?: "Framework specification not compiled by the Framework Toolbox",
    )
}

/**
 * Add a cell to the upload-config section with configuration shared between components
 */
fun UploadCategoryBuilder.addStandardUploadConfigCell(
    component: ComponentBase,
    frameworkUploadOptions: FrameworkUploadOptions? = null,
    unit: String? = null,
    validation: String? = null,
) {
    addUploadCell(
        UploadCellConfigBuilder(
            parentSection = this,
            label =
                component.label ?: throw IllegalStateException(
                    "You must specify a label for ${component.identifier} to generate a view configuration",
                ),
            name = component.identifier,
            explanation = component.uploadPageExplanation,
            shouldDisplay = component.availableIf.toFrameworkBooleanLambda(),
            unit = unit,
            required = component.isRequired,
            uploadComponentName = component.getUploadComponentName(),
            frameworkUploadOptions = frameworkUploadOptions,
            validation = validation,
        ),
    )
}

/**
 * Asserts that a component-bases document-support is in the set of pre-defined values.
 * Used to ensure a unified error-message across components
 */
fun ComponentBase.requireDocumentSupportIn(allowedValues: Set<DocumentSupport>) {
    require(documentSupport in allowedValues) {
        "This component (${javaClass.canonicalName}) does not support document-support $documentSupport. " +
            "Supported values are $allowedValues."
    }
}
