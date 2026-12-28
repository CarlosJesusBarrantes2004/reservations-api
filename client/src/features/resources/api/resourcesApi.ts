import { apiClient } from '../../../shared/api/apiClient'
import type {
  CreateResourceRequest,
  ResourceResponse,
  ResourceSummaryResponse,
} from '../../../shared/api/types'

export function listResources(
  includeInactive = false,
  signal?: AbortSignal,
): Promise<ResourceSummaryResponse[]> {
  return apiClient.get<ResourceSummaryResponse[]>('/resources', {
    query: { includeInactive },
    signal,
  })
}

export function getResource(
  resourceId: string,
  signal?: AbortSignal,
): Promise<ResourceResponse> {
  return apiClient.get<ResourceResponse>(
    `/resources/${encodeURIComponent(resourceId)}`,
    { signal },
  )
}

export function createResource(
  request: CreateResourceRequest,
  signal?: AbortSignal,
): Promise<ResourceResponse> {
  return apiClient.post<ResourceResponse>('/resources', request, { signal })
}

export function deactivateResource(
  resourceId: string,
  signal?: AbortSignal,
): Promise<ResourceResponse> {
  return apiClient.post<ResourceResponse>(
    `/resources/${encodeURIComponent(resourceId)}/deactivate`,
    undefined,
    { signal },
  )
}
