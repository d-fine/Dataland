import {
  type MLDTCellConfig,
  type MLDTConfig,
  type MLDTSectionConfig,
} from '@/components/resources/dataTable/MultiLayerDataTableConfiguration';
import {
  type AvailableMLDTDisplayObjectTypes,
  MLDTDisplayComponentName,
  type MLDTDisplayComponentTypes,
} from '@/components/resources/dataTable/MultiLayerDataTableCellDisplayer';
import { NO_DATA_PROVIDED } from '@/utils/Constants';
type CellDisplayRule<T> = (cellConfig: MLDTCellConfig<T>, dataset: T) => boolean;

/**
 * For QA it is desirable that all fields are displayed to a reviewer even if they should normally not be visible.
 * This function edits a standard view-configuration in a way that it displays all cells but highlights cells that would
 * not be displayed to a user on the view-page. Empty fields are visible at the beginning (or, if not in review mode,
 * only if the original configuration displays them).
 * @param config the input view configuration
 * @param inReviewMode Specifies whether we are in reviewMode
 * @returns the modified hidden-highlighting view-config
 */
export function editMultiLayerDataTableConfigForHighlightingHiddenFieldsShowingEmptyFields<T>(
  config: MLDTConfig<T>,
  inReviewMode: boolean
): MLDTConfig<T> {
  return editConfigForHighlightingHiddenFields(
    config,
    (cellConfig, dataset) => inReviewMode || cellConfig.shouldDisplay(dataset)
  );
}

/**
 * Same as {@link editMultiLayerDataTableConfigForHighlightingHiddenFieldsShowingEmptyFields}, but empty fields are
 * not visible at the beginning.
 * @param config the input view configuration
 * @returns the modified hidden-highlighting view-config
 */
export function editMultiLayerDataTableConfigForHighlightingHiddenFieldsHidingEmptyFields<T>(
  config: MLDTConfig<T>
): MLDTConfig<T> {
  return editConfigForHighlightingHiddenFields(
    config,
    (cellConfig, dataset) =>
      cellConfig.shouldDisplay(dataset) && checkShouldValueBeDisplayed(cellConfig.valueGetter(dataset).displayValue)
  );
}

/**
 * Edits a view-configuration to the show-always directive using the given rule for the visibility of cells
 * @param config the input view configuration
 * @param cellDisplayRule decides whether a cell is visible at the beginning
 * @param displayStatusGettersOfAllParents a list of all the showDisplay-functions of the parents of the section or
 * cell that this function is currently looking at
 * @returns the modified hidden-highlighting view-config
 */
function editConfigForHighlightingHiddenFields<T>(
  config: MLDTConfig<T>,
  cellDisplayRule: CellDisplayRule<T>,
  displayStatusGettersOfAllParents?: Array<(dataset: T) => boolean>
): MLDTConfig<T> {
  return config.map((cellOrSectionConfig) => {
    if (cellOrSectionConfig.type == 'cell') {
      return editCellConfigForHighlightingHiddenFields(
        cellOrSectionConfig,
        cellDisplayRule,
        displayStatusGettersOfAllParents
      );
    } else {
      return editSectionConfigForHighlightingHiddenFields(
        cellOrSectionConfig,
        cellDisplayRule,
        displayStatusGettersOfAllParents
      );
    }
  });
}

/**
 * Edits a single section (and all it's children) to the show-always directive
 * @param sectionConfig the section config to convert
 * @param cellDisplayRule decides whether a cell is visible at the beginning
 * @param displayStatusGettersOfAllParents a list of all the showDisplay-functions of the parents of the section that
 * this function is currently looking at
 * @returns the modified section config
 */
function editSectionConfigForHighlightingHiddenFields<T>(
  sectionConfig: MLDTSectionConfig<T>,
  cellDisplayRule: CellDisplayRule<T>,
  displayStatusGettersOfAllParents?: Array<(dataset: T) => boolean>
): MLDTSectionConfig<T> {
  const displayStatusGetterOfThisSection = sectionConfig.shouldDisplay;
  const displayStatusGettersToPassDownToChildren = ((): Array<(dataset: T) => boolean> => {
    if (displayStatusGettersOfAllParents) {
      displayStatusGettersOfAllParents.push(displayStatusGetterOfThisSection);
      return displayStatusGettersOfAllParents;
    } else {
      return [displayStatusGetterOfThisSection];
    }
  })();

  const sectionlHasAtLeastOneParent = !!displayStatusGettersOfAllParents && displayStatusGettersOfAllParents.length > 0;
  const areThisSectionAndAllParentSectionsDisplayedForTheDataset = (dataset: T): boolean => {
    if (!sectionConfig.shouldDisplay(dataset)) {
      return false;
    } else if (sectionlHasAtLeastOneParent) {
      for (const showDisplay of displayStatusGettersOfAllParents) {
        if (!showDisplay(dataset)) {
          return false;
        }
      }
      return true;
    }
    return true;
  };

  return {
    ...sectionConfig,
    shouldDisplay: () => true,
    children: editConfigForHighlightingHiddenFields(
      sectionConfig.children,
      cellDisplayRule,
      displayStatusGettersToPassDownToChildren
    ),
    areThisSectionAndAllParentSectionsDisplayedForTheDataset: areThisSectionAndAllParentSectionsDisplayedForTheDataset,
  };
}

/**
 * Edits a single cell to the show-always directive
 * @param cellConfig the cell config to convert
 * @param cellDisplayRule decides whether the cell is visible at the beginning
 * @param displayStatusGettersOfAllParents a list of all the showDisplay-functions of the parents of the cell that this
 * function is currently looking at
 * @returns the modified cell config
 */
function editCellConfigForHighlightingHiddenFields<T>(
  cellConfig: MLDTCellConfig<T>,
  cellDisplayRule: CellDisplayRule<T>,
  displayStatusGettersOfAllParents?: Array<(dataset: T) => boolean>
): MLDTCellConfig<T> {
  const cellHasAtLeastOneParent = !!displayStatusGettersOfAllParents && displayStatusGettersOfAllParents.length > 0;
  return {
    ...cellConfig,
    shouldDisplay: (dataset: T): boolean => cellDisplayRule(cellConfig, dataset),
    valueGetter: (dataset: T): AvailableMLDTDisplayObjectTypes => {
      const originalDisplayValue = cellConfig.valueGetter(dataset);
      const areAllParentSectionsDisplayed = (): boolean => {
        if (cellHasAtLeastOneParent) {
          for (const showDisplay of displayStatusGettersOfAllParents) {
            if (!showDisplay(dataset)) {
              return false;
            }
          }
        }
        return true;
      };
      if (
        areAllParentSectionsDisplayed() &&
        cellConfig.shouldDisplay(dataset) &&
        checkShouldValueBeDisplayed(cellConfig.valueGetter(dataset).displayValue)
      ) {
        return originalDisplayValue;
      } else {
        return {
          displayComponentName: MLDTDisplayComponentName.HighlightHiddenCellDisplay,
          displayValue: {
            innerContents: originalDisplayValue,
          },
        };
      }
    },
  };
}

/**
 * Checks if fields with null values should be shown or not
 * @param value This is the displayValue parsed from the field config
 * @returns boolean to set hidden to true or false
 */
function checkShouldValueBeDisplayed(value: MLDTDisplayComponentTypes[MLDTDisplayComponentName]): boolean {
  switch (typeof value) {
    case 'string':
      return !!(value && value != NO_DATA_PROVIDED);
    case 'object':
      if (!!value && 'modalOptions' in value) {
        return !!(
          // prettier-ignore
          value.modalOptions?.data?.listOfRowContents?.length ??
          value.modalOptions?.data?.input ??
          value.modalOptions?.data?.values?.length
        );
      } else if (!!value && 'innerContents' in value) {
        return value.innerContents.displayValue != NO_DATA_PROVIDED && value.innerContents.displayValue != '';
      } else {
        return !!value;
      }

    default:
      return !!value;
  }
}
