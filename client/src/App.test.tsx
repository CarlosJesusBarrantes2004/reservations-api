import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useParams } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import App from './App'
import { renderApp } from './test/renderApp'

function RouteProbe() {
  const { resourceId } = useParams()
  return <p>Recurso {resourceId}</p>
}

describe('App', () => {
  it('renderiza el shell con cabecera, navegación principal y ruta inicial', () => {
    renderApp(<App />)

    expect(screen.getByRole('banner')).toBeInTheDocument()
    expect(screen.getByRole('main')).toHaveAttribute('id', 'contenido-principal')
    expect(
      screen.getByRole('link', { name: 'Saltar al contenido principal' }),
    ).toHaveAttribute('href', '#contenido-principal')
    expect(
      screen.getByRole('navigation', { name: 'Navegación principal' }),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Gestor de Reservas' })).toHaveAttribute(
      'href',
      '/',
    )
    expect(screen.getByRole('link', { name: 'Inicio' })).toHaveAttribute(
      'aria-current',
      'page',
    )
    expect(screen.getByRole('link', { name: 'Recursos' })).toHaveAttribute(
      'href',
      '/resources',
    )
    expect(
      screen.getByRole('heading', {
        level: 1,
        name: /Organiza tus recursos y reservas/,
      }),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver recursos' })).toHaveAttribute(
      'href',
      '/resources',
    )
    expect(screen.queryByText(/Get started|Count is/i)).not.toBeInTheDocument()
  })

  it('muestra el estado 404 de ruta y permite volver al inicio', async () => {
    const user = userEvent.setup()
    renderApp(<App />, { initialEntries: ['/ruta-que-no-existe'] })

    expect(
      screen.getByRole('heading', { level: 2, name: 'Página no encontrada' }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(/La dirección solicitada no existe o ya no está disponible\./),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Volver al inicio' }))

    expect(
      screen.getByRole('heading', {
        level: 1,
        name: /Organiza tus recursos y reservas/,
      }),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Inicio' })).toHaveAttribute(
      'aria-current',
      'page',
    )
  })

  it('renderApp permite montar páginas con rutas parametrizadas', () => {
    renderApp(<RouteProbe />, {
      initialEntries: ['/resources/abc'],
      path: '/resources/:resourceId',
    })

    expect(screen.getByText('Recurso abc')).toBeInTheDocument()
  })
})
