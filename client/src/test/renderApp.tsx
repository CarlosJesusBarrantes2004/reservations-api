import { render, type RenderResult } from '@testing-library/react'
import type { ReactElement } from 'react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'

export interface RenderAppOptions {
  initialEntries?: string[]
  path?: string
}

export function renderApp(
  ui: ReactElement,
  { initialEntries = ['/'], path }: RenderAppOptions = {},
): RenderResult {
  return render(
    <MemoryRouter initialEntries={initialEntries}>
      {path ? (
        <Routes>
          <Route path={path} element={ui} />
        </Routes>
      ) : (
        ui
      )}
    </MemoryRouter>,
  )
}
