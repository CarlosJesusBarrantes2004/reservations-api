import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../../shared/api/errors'
import type {
  CreateResourceRequest,
  ResourceResponse,
} from '../../../shared/api/types'
import {
  createResource as createResourceFixture,
  OTHER_RESOURCE_ID,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { createResource } from '../api/resourcesApi'
import { CreateResourcePage } from './CreateResourcePage'

vi.mock('../api/resourcesApi', () => ({
  createResource: vi.fn(),
}))

const createResourceMock = vi.mocked(createResource)

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function renderCreatePage() {
  return renderApp(<CreateResourcePage />, {
    initialEntries: ['/resources/new'],
    path: '/resources/new',
  })
}

function setField(label: RegExp, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

async function fillValidFields() {
  const user = userEvent.setup()
  setField(/^Nombre/, 'Taller Sur')
  await user.selectOptions(screen.getByLabelText(/^Tipo/), 'WORKSHOP')
  setField(/^Capacidad/, '20')
  setField(/^Ubicación/, 'Sector Norte')
  setField(/^Descripción/, 'Taller de cerámica.')
  setField(/^Zona horaria/, 'Europe/Madrid')
  setField(/^Duración del turno/, '45')
  setField(/^Margen entre turnos/, '10')
}

describe('CreateResourcePage', () => {
  beforeEach(() => {
    createResourceMock.mockReset()
  })

  it('muestra el formulario completo con opciones, restricciones y horario inicial editable', () => {
    renderCreatePage()

    expect(
      screen.getByRole('heading', { level: 1, name: 'Crear recurso' }),
    ).toBeInTheDocument()

    const nameInput = screen.getByLabelText(/^Nombre/)
    expect(nameInput).toBeRequired()
    expect(screen.getByText('Obligatorio. Máximo 100 caracteres.')).toBeInTheDocument()

    const typeSelect = screen.getByLabelText(/^Tipo/)
    expect(typeSelect).toBeRequired()
    const typeOptions = within(typeSelect).getAllByRole('option')
    expect(typeOptions).toHaveLength(5)
    expect(typeOptions.map((option) => option.textContent)).toEqual([
      'Cancha',
      'Consultorio',
      'Barbería',
      'Taller',
      'Otro',
    ])
    expect(typeSelect).toHaveValue('COURT')

    expect(screen.getByLabelText(/^Capacidad/)).toBeRequired()
    expect(screen.getByLabelText(/^Capacidad/)).toHaveValue(1)
    expect(screen.getByText('Obligatorio. Debe ser al menos 1.')).toBeInTheDocument()
    expect(screen.getByLabelText(/^Ubicación/)).not.toBeRequired()
    expect(screen.getByText('Opcional. Máximo 150 caracteres.')).toBeInTheDocument()
    expect(screen.getByLabelText(/^Descripción/)).not.toBeRequired()
    expect(screen.getByText('Opcional. Máximo 500 caracteres.')).toBeInTheDocument()

    const timezoneInput = screen.getByLabelText(/^Zona horaria/)
    expect(timezoneInput).toBeRequired()
    const browserTimeZone =
      Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
    expect(timezoneInput).toHaveValue(browserTimeZone)
    expect(
      screen.getByText('Obligatorio. Identificador IANA, por ejemplo Europe/Madrid.'),
    ).toBeInTheDocument()

    expect(screen.getByLabelText(/^Duración del turno/)).toBeRequired()
    expect(screen.getByLabelText(/^Duración del turno/)).toHaveValue(60)
    expect(screen.getByLabelText(/^Margen entre turnos/)).toBeRequired()
    expect(screen.getByLabelText(/^Margen entre turnos/)).toHaveValue(0)

    for (const day of ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes']) {
      expect(screen.getByRole('checkbox', { name: day })).toBeChecked()
    }
    expect(screen.getByRole('checkbox', { name: 'Sábado' })).not.toBeChecked()
    expect(screen.getByRole('checkbox', { name: 'Domingo' })).not.toBeChecked()

    expect(screen.getByLabelText('Apertura de Lunes')).toHaveValue('09:00')
    expect(screen.getByLabelText('Apertura de Lunes')).toBeEnabled()
    expect(screen.getByLabelText('Cierre de Lunes')).toHaveValue('18:00')
    expect(screen.getByLabelText('Apertura de Sábado')).toBeDisabled()
    expect(screen.getByLabelText('Cierre de Sábado')).toBeDisabled()
    expect(screen.getAllByText('Abierto')).toHaveLength(5)
    expect(screen.getAllByText('Cerrado')).toHaveLength(2)
    expect(
      screen.getByText(
        'Marca los días de apertura. Los días no marcados se consideran cerrados.',
      ),
    ).toBeInTheDocument()

    expect(screen.getByRole('button', { name: 'Crear recurso' })).toBeEnabled()
    expect(screen.getByRole('link', { name: 'Cancelar' })).toHaveAttribute(
      'href',
      '/resources',
    )
  })

  it('envía días abiertos y cerrados, evita envíos duplicados y muestra confirmación con enlace al detalle', async () => {
    const request = deferred<ResourceResponse>()
    createResourceMock.mockReturnValue(request.promise)
    const user = userEvent.setup()

    renderCreatePage()
    await fillValidFields()

    await user.click(screen.getByRole('checkbox', { name: 'Miércoles' }))
    expect(screen.getByRole('checkbox', { name: 'Miércoles' })).not.toBeChecked()
    expect(screen.getByLabelText('Apertura de Miércoles')).toBeDisabled()

    await user.click(screen.getByRole('checkbox', { name: 'Sábado' }))
    expect(screen.getByRole('checkbox', { name: 'Sábado' })).toBeChecked()
    expect(screen.getByLabelText('Apertura de Sábado')).toBeEnabled()
    fireEvent.change(screen.getByLabelText('Apertura de Sábado'), {
      target: { value: '10:00' },
    })
    fireEvent.change(screen.getByLabelText('Cierre de Sábado'), {
      target: { value: '14:00' },
    })

    await user.click(screen.getByRole('button', { name: 'Crear recurso' }))

    expect(createResourceMock).toHaveBeenCalledTimes(1)
    const expectedPayload: CreateResourceRequest = {
      name: 'Taller Sur',
      type: 'WORKSHOP',
      capacity: 20,
      location: 'Sector Norte',
      description: 'Taller de cerámica.',
      timezone: 'Europe/Madrid',
      slotDurationMinutes: 45,
      bufferMinutes: 10,
      schedule: [
        { dayOfWeek: 'MONDAY', openingTime: '09:00', closingTime: '18:00' },
        { dayOfWeek: 'TUESDAY', openingTime: '09:00', closingTime: '18:00' },
        { dayOfWeek: 'THURSDAY', openingTime: '09:00', closingTime: '18:00' },
        { dayOfWeek: 'FRIDAY', openingTime: '09:00', closingTime: '18:00' },
        { dayOfWeek: 'SATURDAY', openingTime: '10:00', closingTime: '14:00' },
      ],
    }
    expect(createResourceMock).toHaveBeenCalledWith(expectedPayload)
    expect(screen.getByRole('status')).toHaveTextContent('Creando recurso…')
    expect(screen.getByRole('button', { name: 'Creando recurso…' })).toBeDisabled()

    fireEvent.submit(
      screen.getByRole('button', { name: 'Creando recurso…' }).closest('form')!,
    )
    expect(createResourceMock).toHaveBeenCalledTimes(1)

    const created = createResourceFixture({
      id: OTHER_RESOURCE_ID,
      name: 'Taller Sur',
      type: 'WORKSHOP',
      capacity: 20,
    })
    await act(async () => {
      request.resolve(created)
    })

    expect(screen.getByText('Recurso creado')).toBeInTheDocument()
    expect(
      screen.getByText('El recurso Taller Sur se creó correctamente.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver detalle del recurso' })).toHaveAttribute(
      'href',
      `/resources/${OTHER_RESOURCE_ID}`,
    )
    expect(screen.queryByLabelText(/^Nombre/)).not.toBeInTheDocument()
  })

  it('valida campos obligatorios, restricciones básicas y días abiertos antes de enviar', async () => {
    const user = userEvent.setup()
    renderCreatePage()

    setField(/^Capacidad/, '0')
    setField(/^Zona horaria/, '')
    setField(/^Duración del turno/, '0')
    setField(/^Margen entre turnos/, '-1')
    for (const day of ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes']) {
      await user.click(screen.getByRole('checkbox', { name: day }))
    }

    await user.click(screen.getByRole('button', { name: 'Crear recurso' }))

    expect(createResourceMock).not.toHaveBeenCalled()
    expect(screen.getByText('El nombre es obligatorio.')).toBeInTheDocument()
    expect(screen.getByText('La capacidad debe ser al menos 1.')).toBeInTheDocument()
    expect(screen.getByText('La zona horaria es obligatoria.')).toBeInTheDocument()
    expect(
      screen.getByText('La duración de turno debe ser mayor que cero.'),
    ).toBeInTheDocument()
    expect(
      screen.getByText('El margen debe ser mayor o igual que cero.'),
    ).toBeInTheDocument()
    expect(
      screen.getByText('Debe informar al menos un día de atención.'),
    ).toBeInTheDocument()
    expect(
      screen.getByText('Revisa los campos marcados antes de continuar.'),
    ).toBeInTheDocument()
    expect(screen.getByLabelText(/^Nombre/)).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByLabelText(/^Capacidad/)).toHaveAttribute('aria-invalid', 'true')
  })

  it('muestra 400 por campo, conserva valores y presenta errores no visibles como generales', async () => {
    createResourceMock.mockRejectedValue(
      new ApiRequestError({
        status: 400,
        code: 'VALIDATION_ERROR',
        message: 'Revisa los datos del recurso.',
        errors: [
          { field: 'name', message: 'El nombre no es válido para el servidor.' },
          { field: 'capacity', message: 'La capacidad indicada no es válida.' },
          { field: 'unexpectedField', message: 'Hay un dato adicional no permitido.' },
        ],
      }),
    )
    const user = userEvent.setup()
    renderCreatePage()

    setField(/^Nombre/, 'Cancha Central')
    setField(/^Capacidad/, '8')
    setField(/^Ubicación/, 'Sector Norte')
    await user.click(screen.getByRole('button', { name: 'Crear recurso' }))

    expect(
      await screen.findByText(
        'Revisa los datos del recurso. Hay un dato adicional no permitido.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByText('No se pudo crear el recurso')).toBeInTheDocument()
    expect(
      screen.getByText('El nombre no es válido para el servidor.'),
    ).toBeInTheDocument()
    expect(screen.getByText('La capacidad indicada no es válida.')).toBeInTheDocument()

    const nameInput = screen.getByLabelText(/^Nombre/)
    expect(nameInput).toHaveValue('Cancha Central')
    expect(nameInput).toHaveAttribute('aria-invalid', 'true')
    expect(nameInput).toHaveAccessibleDescription(
      /El nombre no es válido para el servidor\./,
    )
    const capacityInput = screen.getByLabelText(/^Capacidad/)
    expect(capacityInput).toHaveValue(8)
    expect(capacityInput).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByLabelText(/^Ubicación/)).toHaveValue('Sector Norte')

    expect(createResourceMock).toHaveBeenCalledTimes(1)
    expect(screen.queryByText('Recurso creado')).not.toBeInTheDocument()
  })

  it('muestra 409 de nombre duplicado, conserva el formulario y no presenta la creación como exitosa', async () => {
    createResourceMock.mockRejectedValue(
      new ApiRequestError({ status: 409, code: 'DUPLICATE_RESOURCE_NAME' }),
    )
    const user = userEvent.setup()
    renderCreatePage()

    setField(/^Nombre/, 'Cancha Central')
    setField(/^Capacidad/, '8')
    await user.click(screen.getByRole('button', { name: 'Crear recurso' }))

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo crear el recurso')
    expect(alert).toHaveTextContent('Ya existe un recurso con ese nombre.')
    expect(alert).not.toHaveTextContent('DUPLICATE_RESOURCE_NAME')
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Cancha Central')
    expect(screen.getByLabelText(/^Capacidad/)).toHaveValue(8)
    expect(screen.getByRole('button', { name: 'Crear recurso' })).toBeEnabled()
    expect(screen.queryByText('Recurso creado')).not.toBeInTheDocument()
    expect(
      screen.queryByRole('link', { name: 'Ver detalle del recurso' }),
    ).not.toBeInTheDocument()
  })

  it('conserva los datos ante error de red y permite reintentar hasta completar la creación', async () => {
    createResourceMock
      .mockRejectedValueOnce(new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }))
      .mockResolvedValueOnce(
        createResourceFixture({
          id: OTHER_RESOURCE_ID,
          name: 'Cancha Central',
        }),
      )
    const user = userEvent.setup()
    renderCreatePage()

    setField(/^Nombre/, 'Cancha Central')
    setField(/^Capacidad/, '8')
    setField(/^Zona horaria/, 'Europe/Madrid')
    await user.click(screen.getByRole('button', { name: 'Crear recurso' }))

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo crear el recurso')
    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Cancha Central')
    expect(screen.getByLabelText(/^Capacidad/)).toHaveValue(8)
    expect(screen.getByLabelText(/^Zona horaria/)).toHaveValue('Europe/Madrid')
    expect(screen.getByRole('button', { name: 'Crear recurso' })).toBeEnabled()

    await user.click(screen.getByRole('button', { name: 'Crear recurso' }))

    await waitFor(() => expect(createResourceMock).toHaveBeenCalledTimes(2))
    expect(createResourceMock.mock.calls[0][0]).toEqual(
      createResourceMock.mock.calls[1][0],
    )
    expect(await screen.findByText('Recurso creado')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver detalle del recurso' })).toHaveAttribute(
      'href',
      `/resources/${OTHER_RESOURCE_ID}`,
    )
  })
})
