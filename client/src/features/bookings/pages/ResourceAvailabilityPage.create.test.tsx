import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../../shared/api/errors'
import type {
  AvailabilityResponse,
  BookingResponse,
  CreateBookingRequest,
} from '../../../shared/api/types'
import { formatDateTimeWithZone } from '../../../shared/utils/dateTime'
import {
  BOOKING_ID,
  createAvailability,
  createBooking as createBookingFixture,
  createResource,
  createSlotAvailability,
  INSTANT,
  RESOURCE_ID,
  SECOND_END_INSTANT,
  SECOND_INSTANT,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { getResource } from '../../resources/api/resourcesApi'
import { createBooking, getAvailability } from '../api/bookingsApi'
import { ResourceAvailabilityPage } from './ResourceAvailabilityPage'

vi.mock('../api/bookingsApi', () => ({
  createBooking: vi.fn(),
  getAvailability: vi.fn(),
}))

vi.mock('../../resources/api/resourcesApi', () => ({
  getResource: vi.fn(),
}))

const getAvailabilityMock = vi.mocked(getAvailability)
const getResourceMock = vi.mocked(getResource)
const createBookingMock = vi.mocked(createBooking)

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function renderAvailabilityPage() {
  return renderApp(<ResourceAvailabilityPage />, {
    initialEntries: [`/resources/${RESOURCE_ID}/availability`],
    path: '/resources/:resourceId/availability',
  })
}

function availabilityWithFreeSlot(from = '2027-01-10', to = '2027-01-16'): AvailabilityResponse {
  return createAvailability({
    from,
    to,
    slots: [
      createSlotAvailability({
        startAt: INSTANT,
        endAt: '2027-01-10T10:00:00Z',
        available: true,
      }),
    ],
  })
}

async function openBookingForm() {
  const user = userEvent.setup()
  renderAvailabilityPage()
  const freeSlot = await screen.findByRole('button', { name: /10:00–11:00/ })
  await user.click(freeSlot)
  await user.click(screen.getByRole('button', { name: 'Reservar turno' }))
  return user
}

function fillBookingForm(
  values: Partial<Record<'clientName' | 'email' | 'phone' | 'note', string>> = {},
) {
  const fields = {
    clientName: 'Ana Pérez',
    email: 'ana@example.com',
    phone: '+34 600 123 456',
    note: 'Primera reserva',
    ...values,
  }
  fireEvent.change(screen.getByLabelText(/^Nombre/), {
    target: { value: fields.clientName },
  })
  fireEvent.change(screen.getByLabelText(/^Email/), {
    target: { value: fields.email },
  })
  fireEvent.change(screen.getByLabelText(/^Teléfono/), {
    target: { value: fields.phone },
  })
  fireEvent.change(screen.getByLabelText(/^Nota/), {
    target: { value: fields.note },
  })
}

function findAlertByTitle(title: string): HTMLElement {
  const titleElement = screen.getByText(title)
  const alert = titleElement.closest('[role="alert"]')
  if (!(alert instanceof HTMLElement)) {
    throw new Error(`No se encontró el aviso "${title}".`)
  }
  return alert
}

function futureExpiresAt(): string {
  return new Date(Date.now() + 5 * 60_000).toISOString()
}

describe('ResourceAvailabilityPage — creación de reserva PENDING', () => {
  beforeEach(() => {
    getAvailabilityMock.mockReset()
    getResourceMock.mockReset()
    createBookingMock.mockReset()
    getResourceMock.mockResolvedValue(createResource())
    getAvailabilityMock.mockResolvedValue(availabilityWithFreeSlot())
  })

  it('muestra el formulario, crea una reserva PENDING sin duplicar envíos y confirma con cuenta regresiva', async () => {
    const createRequest = deferred<BookingResponse>()
    createBookingMock.mockReturnValue(createRequest.promise)
    const user = userEvent.setup()

    renderAvailabilityPage()
    const freeSlot = await screen.findByRole('button', { name: /10:00–11:00/ })
    await user.click(freeSlot)

    expect(screen.getByRole('status')).toHaveTextContent(
      'Turno seleccionado: 10/01/2027 10:00–11:00 (Europe/Madrid)',
    )
    await user.click(screen.getByRole('button', { name: 'Reservar turno' }))

    expect(
      screen.getByRole('heading', { level: 2, name: 'Datos de la reserva' }),
    ).toBeInTheDocument()
    expect(screen.getByText('Cancha Central')).toBeInTheDocument()
    expect(screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)')).toBeInTheDocument()
    expect(screen.getByLabelText(/^Nombre/)).toBeRequired()
    expect(screen.getByLabelText(/^Email/)).toBeRequired()
    expect(screen.getByLabelText(/^Teléfono/)).not.toBeRequired()
    expect(screen.getByLabelText(/^Nota/)).not.toBeRequired()
    expect(screen.getByText('Obligatorio. Máximo 100 caracteres.')).toBeInTheDocument()
    expect(
      screen.getByText('Obligatorio. Email válido, máximo 150 caracteres.'),
    ).toBeInTheDocument()
    expect(screen.getByText('Opcional. Máximo 30 caracteres.')).toBeInTheDocument()
    expect(screen.getByText('Opcional. Máximo 500 caracteres.')).toBeInTheDocument()

    fillBookingForm()
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    const expectedRequest: CreateBookingRequest = {
      resourceId: RESOURCE_ID,
      startAt: INSTANT,
      clientName: 'Ana Pérez',
      email: 'ana@example.com',
      phone: '+34 600 123 456',
      note: 'Primera reserva',
    }
    expect(createBookingMock).toHaveBeenCalledTimes(1)
    expect(createBookingMock).toHaveBeenCalledWith(expectedRequest)
    expect(screen.getByRole('status')).toHaveTextContent('Creando reserva…')
    const creatingButton = screen.getByRole('button', { name: 'Creando reserva…' })
    expect(creatingButton).toBeDisabled()

    fireEvent.submit(creatingButton.closest('form')!)
    expect(createBookingMock).toHaveBeenCalledTimes(1)

    const expiresAt = futureExpiresAt()
    const createdBooking = createBookingFixture({
      id: BOOKING_ID,
      startAt: INSTANT,
      endAt: '2027-01-10T10:00:00Z',
      status: 'PENDING',
      expiresAt,
    })
    await act(async () => {
      createRequest.resolve(createdBooking)
    })

    expect(screen.getByText('Reserva temporal creada')).toBeInTheDocument()
    expect(screen.getByText(BOOKING_ID)).toBeInTheDocument()
    expect(screen.getByText('PENDIENTE')).toBeInTheDocument()
    expect(screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)')).toBeInTheDocument()
    expect(
      screen.getByText(formatDateTimeWithZone(expiresAt, 'Europe/Madrid')),
    ).toBeInTheDocument()
    expect(screen.getByText(/Tiempo restante:/)).toBeInTheDocument()
    expect(screen.queryByLabelText(/^Nombre/)).not.toBeInTheDocument()
    expect(createBookingMock).toHaveBeenCalledTimes(1)
  })

  it('valida localmente obligatorios y restricciones básicas antes de llamar a la API', async () => {
    const user = await openBookingForm()

    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    expect(createBookingMock).not.toHaveBeenCalled()
    expect(screen.getByText('El nombre es obligatorio.')).toBeInTheDocument()
    expect(screen.getByText('El email es obligatorio.')).toBeInTheDocument()
    expect(
      screen.getByText('Revisa los campos marcados antes de continuar.'),
    ).toBeInTheDocument()

    fillBookingForm({
      clientName: 'a'.repeat(101),
      email: 'correo-invalido',
      phone: '1'.repeat(31),
      note: 'n'.repeat(501),
    })
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    expect(createBookingMock).not.toHaveBeenCalled()
    expect(
      screen.getByText('El nombre no puede superar los 100 caracteres.'),
    ).toBeInTheDocument()
    expect(screen.getByText('El email no tiene un formato válido.')).toBeInTheDocument()
    expect(
      screen.getByText('El teléfono no puede superar los 30 caracteres.'),
    ).toBeInTheDocument()
    expect(
      screen.getByText('La nota no puede superar los 500 caracteres.'),
    ).toBeInTheDocument()
  })

  it('ante 409 con turno sugerido conserva datos, permite actualizar y precarga la sugerencia sin autoenvío', async () => {
    createBookingMock.mockRejectedValue(
      new ApiRequestError({
        status: 409,
        code: 'SLOT_NOT_AVAILABLE',
        suggestedSlot: {
          startAt: SECOND_INSTANT,
          endAt: SECOND_END_INSTANT,
        },
      }),
    )
    const user = await openBookingForm()
    fillBookingForm()
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    await waitFor(() =>
      expect(screen.getByText('El turno ya no está disponible')).toBeInTheDocument(),
    )
    const conflictAlert = findAlertByTitle('El turno ya no está disponible')
    expect(conflictAlert).toHaveTextContent(
      'El turno seleccionado ya no está disponible.',
    )
    expect(conflictAlert).toHaveTextContent(
      'Sugerencia informativa (no garantizada): 10/01/2027 12:00–13:00 (Europe/Madrid)',
    )
    expect(conflictAlert).not.toHaveTextContent('SLOT_NOT_AVAILABLE')
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')
    expect(screen.getByLabelText(/^Email/)).toHaveValue('ana@example.com')
    expect(screen.getByLabelText(/^Teléfono/)).toHaveValue('+34 600 123 456')
    expect(screen.getByLabelText(/^Nota/)).toHaveValue('Primera reserva')
    expect(screen.queryByText('Reserva temporal creada')).not.toBeInTheDocument()
    expect(createBookingMock).toHaveBeenCalledTimes(1)

    await user.click(
      within(conflictAlert).getByRole('button', { name: 'Actualizar disponibilidad' }),
    )
    await waitFor(() => expect(getAvailabilityMock).toHaveBeenCalledTimes(2))
    expect(
      await screen.findByRole('region', { name: '10/01/2027' }),
    ).toBeInTheDocument()
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')

    await user.click(
      screen.getByRole('button', { name: 'Seleccionar turno sugerido' }),
    )

    expect(createBookingMock).toHaveBeenCalledTimes(1)
    expect(screen.queryByText('El turno ya no está disponible')).not.toBeInTheDocument()
    const formSection = screen
      .getByRole('heading', { level: 2, name: 'Datos de la reserva' })
      .closest('section')!
    expect(
      within(formSection).getByText('10/01/2027 12:00–13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')
    expect(screen.getByLabelText(/^Email/)).toHaveValue('ana@example.com')
    expect(screen.getByRole('button', { name: 'Crear reserva' })).toBeEnabled()
  })

  it('ante 409 sin turno sugerido muestra el conflicto sin ofrecer sugerencia', async () => {
    createBookingMock.mockRejectedValue(
      new ApiRequestError({ status: 409, code: 'SLOT_NOT_AVAILABLE' }),
    )
    const user = await openBookingForm()
    fillBookingForm()
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    const conflictAlert = await waitFor(() =>
      findAlertByTitle('El turno ya no está disponible'),
    )

    expect(conflictAlert).toHaveTextContent(
      'El turno seleccionado ya no está disponible.',
    )
    expect(
      within(conflictAlert).queryByRole('button', {
        name: 'Seleccionar turno sugerido',
      }),
    ).not.toBeInTheDocument()
    expect(conflictAlert).not.toHaveTextContent('Sugerencia informativa')
    expect(
      within(conflictAlert).getByRole('button', { name: 'Actualizar disponibilidad' }),
    ).toBeInTheDocument()
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')
    expect(screen.queryByText('Reserva temporal creada')).not.toBeInTheDocument()
  })

  it('ante 409 por límite de reserva pendiente por email explica el motivo y conserva los datos', async () => {
    createBookingMock.mockRejectedValue(
      new ApiRequestError({
        status: 409,
        code: 'PENDING_BOOKING_LIMIT_EXCEEDED',
      }),
    )
    const user = await openBookingForm()
    fillBookingForm({ email: 'ana@example.com' })
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    const conflictAlert = await waitFor(() =>
      findAlertByTitle('Límite de reservas pendientes'),
    )

    expect(conflictAlert).toHaveTextContent(
      'El email ya tiene una reserva pendiente vigente. Confírmala, cancélala o espera a que expire antes de crear otra.',
    )
    expect(conflictAlert).not.toHaveTextContent(
      'PENDING_BOOKING_LIMIT_EXCEEDED',
    )
    expect(
      within(conflictAlert).queryByRole('button', {
        name: 'Seleccionar turno sugerido',
      }),
    ).not.toBeInTheDocument()
    expect(screen.getByLabelText(/^Email/)).toHaveValue('ana@example.com')
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')
    expect(screen.queryByText('Reserva temporal creada')).not.toBeInTheDocument()
  })

  it('asocia errores 400 a los campos visibles, muestra los no visibles como generales y conserva valores', async () => {
    createBookingMock.mockRejectedValue(
      new ApiRequestError({
        status: 400,
        code: 'VALIDATION_ERROR',
        message: 'Revisa los datos de la reserva.',
        errors: [
          { field: 'email', message: 'El email no es válido para el servidor.' },
          { field: 'startAt', message: 'El turno indicado no es válido.' },
        ],
      }),
    )
    const user = await openBookingForm()
    fillBookingForm()
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    const errorAlert = await waitFor(() =>
      findAlertByTitle('No se pudo crear la reserva'),
    )

    expect(errorAlert).toHaveTextContent(
      'Revisa los datos de la reserva. El turno indicado no es válido.',
    )
    expect(errorAlert).not.toHaveTextContent('VALIDATION_ERROR')
    expect(
      screen.getByText('El email no es válido para el servidor.'),
    ).toBeInTheDocument()
    const emailInput = screen.getByLabelText(/^Email/)
    expect(emailInput).toHaveAttribute('aria-invalid', 'true')
    expect(emailInput).toHaveAccessibleDescription(
      /El email no es válido para el servidor\./,
    )
    expect(emailInput).toHaveValue('ana@example.com')
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')
    expect(screen.getByLabelText(/^Teléfono/)).toHaveValue('+34 600 123 456')
    expect(screen.getByLabelText(/^Nota/)).toHaveValue('Primera reserva')
    expect(screen.queryByText('Reserva temporal creada')).not.toBeInTheDocument()
    expect(createBookingMock).toHaveBeenCalledTimes(1)
  })

  it('muestra un mensaje general comprensible si el 400 llega sin detalle de campos', async () => {
    createBookingMock.mockRejectedValue(
      new ApiRequestError({ status: 400, code: 'VALIDATION_ERROR' }),
    )
    const user = await openBookingForm()
    fillBookingForm()
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    const errorAlert = await waitFor(() =>
      findAlertByTitle('No se pudo crear la reserva'),
    )

    expect(errorAlert).toHaveTextContent(
      'Los datos de la solicitud no son válidos.',
    )
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')
    expect(screen.queryByText('Reserva temporal creada')).not.toBeInTheDocument()
    expect(createBookingMock).toHaveBeenCalledTimes(1)
  })

  it('ante error de red no asume creación, conserva datos y permite reintentar con el mismo payload', async () => {
    const expiresAt = futureExpiresAt()
    const createdBooking = createBookingFixture({ expiresAt })
    createBookingMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockResolvedValueOnce(createdBooking)
    const user = await openBookingForm()
    fillBookingForm()
    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    const errorAlert = await waitFor(() =>
      findAlertByTitle('No se pudo confirmar el resultado'),
    )

    expect(errorAlert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    expect(screen.queryByText('Reserva temporal creada')).not.toBeInTheDocument()
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana Pérez')
    expect(screen.getByLabelText(/^Email/)).toHaveValue('ana@example.com')
    expect(screen.getByRole('button', { name: 'Crear reserva' })).toBeEnabled()

    await user.click(screen.getByRole('button', { name: 'Crear reserva' }))

    await waitFor(() => expect(createBookingMock).toHaveBeenCalledTimes(2))
    expect(createBookingMock.mock.calls[0]).toEqual(createBookingMock.mock.calls[1])
    expect(await screen.findByText('Reserva temporal creada')).toBeInTheDocument()
    expect(screen.getByText(BOOKING_ID)).toBeInTheDocument()
  })
})
