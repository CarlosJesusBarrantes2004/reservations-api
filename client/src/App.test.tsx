import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useParams } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { getAvailability, getBooking, getHistory, listBookings } from './features/bookings/api/bookingsApi'
import { createResource, getResource, listResources } from './features/resources/api/resourcesApi'
import {
  BOOKING_ID,
  createAvailability,
  createBooking as createBookingFixture,
  createBookingEvent,
  createResource as createResourceFixture,
  createResourceSummary,
  END_INSTANT,
  INSTANT,
  RESOURCE_ID,
} from './test/fixtures'
import { renderApp } from './test/renderApp'

vi.mock('./features/resources/api/resourcesApi', () => ({
  listResources: vi.fn(),
  getResource: vi.fn(),
  createResource: vi.fn(),
  deactivateResource: vi.fn(),
}))

vi.mock('./features/bookings/api/bookingsApi', () => ({
  getAvailability: vi.fn(),
  createBooking: vi.fn(),
  listBookings: vi.fn(),
  getBooking: vi.fn(),
  getHistory: vi.fn(),
  confirm: vi.fn(),
  cancel: vi.fn(),
  reschedule: vi.fn(),
}))

const listResourcesMock = vi.mocked(listResources)
const getResourceMock = vi.mocked(getResource)
const createResourceMock = vi.mocked(createResource)
const getAvailabilityMock = vi.mocked(getAvailability)
const listBookingsMock = vi.mocked(listBookings)
const getBookingMock = vi.mocked(getBooking)
const getHistoryMock = vi.mocked(getHistory)

function RouteProbe() {
  const { resourceId } = useParams()
  return <p>Recurso {resourceId}</p>
}

describe('App', () => {
  beforeEach(() => {
    listResourcesMock.mockReset()
    getResourceMock.mockReset()
    createResourceMock.mockReset()
    getAvailabilityMock.mockReset()
    listBookingsMock.mockReset()
    getBookingMock.mockReset()
    getHistoryMock.mockReset()

    listResourcesMock.mockResolvedValue([createResourceSummary()])
    getResourceMock.mockResolvedValue(createResourceFixture())
    getAvailabilityMock.mockResolvedValue(createAvailability())
    listBookingsMock.mockResolvedValue([
      createBookingFixture({
        status: 'CONFIRMED',
        expiresAt: null,
        confirmedAt: '2027-01-09T09:05:00Z',
      }),
    ])
    getBookingMock.mockResolvedValue(
      createBookingFixture({
        status: 'CONFIRMED',
        expiresAt: null,
        confirmedAt: '2027-01-09T09:05:00Z',
      }),
    )
    getHistoryMock.mockResolvedValue([
      createBookingEvent({
        occurredAt: INSTANT,
        startAt: INSTANT,
        endAt: END_INSTANT,
      }),
      createBookingEvent({
        eventType: 'CONFIRMED',
        occurredAt: '2027-01-10T11:00:00Z',
        fromStatus: 'PENDING',
        toStatus: 'CONFIRMED',
        startAt: INSTANT,
        endAt: END_INSTANT,
      }),
    ])
  })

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

  it('integra la navegación de recursos, alta, disponibilidad, reservas, detalle contextual e historial con reprogramación en hora local', async () => {
    const user = userEvent.setup()
    renderApp(<App />, { initialEntries: ['/resources'] })

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Recursos' }),
    ).toBeInTheDocument()
    expect(
      await screen.findByRole('heading', { level: 2, name: 'Cancha Central' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Crear recurso' }))
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Crear recurso' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Volver al listado' }))
    await user.click(
      await screen.findByRole('link', {
        name: 'Ver detalle de Cancha Central',
      }),
    )
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Ver disponibilidad' }))
    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Disponibilidad de Cancha Central',
      }),
    ).toBeInTheDocument()
    expect(
      await screen.findByRole('button', { name: /10:00–11:00/ }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Volver al recurso' }))
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Ver reservas' }))
    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Reservas de Cancha Central',
      }),
    ).toBeInTheDocument()

    const detailLink = await screen.findByRole('link', {
      name: `Ver detalle de la reserva ${BOOKING_ID}`,
    })
    expect(detailLink).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}`,
    )
    await user.click(detailLink)

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
    expect(screen.getByText(/Zona horaria del recurso:/)).toHaveTextContent(
      'Europe/Madrid',
    )
    expect(
      screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    ).toBeInTheDocument()

    const historyLink = screen.getByRole('link', { name: 'Ver historial' })
    expect(historyLink).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}/history`,
    )
    await user.click(historyLink)

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Historial de la reserva',
      }),
    ).toBeInTheDocument()
    expect(screen.getByText(/Zona horaria del recurso:/)).toHaveTextContent(
      'Europe/Madrid',
    )
    expect(
      screen.getByText('10/01/2027 10:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      screen.getAllByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toHaveLength(2)
    expect(
      screen.getByRole('link', { name: 'Volver a la reserva' }),
    ).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}`,
    )

    await user.click(screen.getByRole('link', { name: 'Volver a la reserva' }))
    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()

    await user.click(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    )
    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Reprogramar reserva',
      }),
    ).toBeInTheDocument()
    expect(
      await screen.findByRole('heading', {
        level: 3,
        name: 'Disponibilidad actual del recurso',
      }),
    ).toBeInTheDocument()
  })

  it('en acceso directo muestra UTC sin reprogramación y navega al historial directo en UTC', async () => {
    const user = userEvent.setup()
    renderApp(<App />, { initialEntries: [`/bookings/${BOOKING_ID}`] })

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
    expect(getResourceMock).not.toHaveBeenCalled()
    expect(screen.getByText(/Fechas y horas en/)).toHaveTextContent('UTC')
    expect(
      screen.getByText('10/01/2027 09:00–10:00 (UTC)'),
    ).toBeInTheDocument()
    expect(screen.getByText('Reprogramación no disponible')).toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: /Reprogramar reserva/i }),
    ).not.toBeInTheDocument()

    const historyLink = screen.getByRole('link', { name: 'Ver historial' })
    expect(historyLink).toHaveAttribute(
      'href',
      `/bookings/${BOOKING_ID}/history`,
    )
    await user.click(historyLink)

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Historial de la reserva',
      }),
    ).toBeInTheDocument()
    expect(getResourceMock).not.toHaveBeenCalled()
    expect(
      screen.getByText(/acceso directo sin contexto de recurso/),
    ).toBeInTheDocument()
    expect(screen.getByText('10/01/2027 09:00 (UTC)')).toBeInTheDocument()
    expect(
      screen.getAllByText('10/01/2027 09:00–10:00 (UTC)'),
    ).toHaveLength(2)
    expect(
      screen.getByRole('link', { name: 'Volver a la reserva' }),
    ).toHaveAttribute('href', `/bookings/${BOOKING_ID}`)

    await user.click(
      screen.getByRole('link', { name: 'Volver al listado de recursos' }),
    )
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Recursos' }),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Recursos' })).toHaveAttribute(
      'aria-current',
      'page',
    )
  })
})
