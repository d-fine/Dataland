export const companyDataKeys = {
  all: ['companyData'] as const,
  byCompanyId: (companyId: string | undefined) => ['companyData', companyId] as const,
  validation: (identifiers: string[] | undefined) => ['companyData', 'validation', identifiers] as const,
};
