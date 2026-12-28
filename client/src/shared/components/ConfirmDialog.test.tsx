import { useState } from 'react'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ConfirmDialog } from './ConfirmDialog'
import { FeedbackBanner } from './FeedbackBanner'
import { FormField } from './FormField'
import { StatusBadge } from './StatusBadge'
import { EmptyState, ErrorState, LoadingState, NotFoundState } from './StateFeedback'

interface DialogHarnessProps {
  onConfirm?: () => void
  onCancel?: () => void
  confirmLabel?: string
}

function DialogHarness({
  onConfirm = () => undefined,
  onCancel = () => undefined,
  confirmLabel,
}: DialogHarnessProps) {
  const [open, setOpen] = useState(false)

  return (
    <div>
      <button type="button" onClick={() => setOpen(true)}>
        Abrir diálogo
      </button>
      <ConfirmDialog
        open={open}
        title="¿Desactivar recurso?"
        description="El recurso dejará de estar disponible para nuevas reservas."
        confirmLabel={confirmLabel}
        onCancel={() => {
          onCancel()
          setOpen(false)
        }}
        onConfirm={() => {
          onConfirm()
          setOpen(false)
        }}
      />
    </div>
  )
}

describe('ConfirmDialog', () => {
  it('se abre con semántica accesible, descripción y foco inicial seguro', async () => {
    const user = userEvent.setup()
    render(<DialogHarness />)

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Abrir diálogo' }))

    const dialog = screen.getByRole('dialog', { name: '¿Desactivar recurso?' })
    expect(dialog).toHaveAttribute('aria-modal', 'true')
    expect(dialog).toHaveAccessibleDescription(
      'El recurso dejará de estar disponible para nuevas reservas.',
    )
    expect(screen.getByRole('button', { name: 'Cancelar' })).toHaveFocus()
  })

  it('cancela con el botón Cancelar y devuelve el foco al disparador', async () => {
    const user = userEvent.setup()
    const onCancel = vi.fn()
    const onConfirm = vi.fn()
    render(<DialogHarness onCancel={onCancel} onConfirm={onConfirm} />)

    const trigger = screen.getByRole('button', { name: 'Abrir diálogo' })
    await user.click(trigger)
    await user.click(screen.getByRole('button', { name: 'Cancelar' }))

    expect(onCancel).toHaveBeenCalledTimes(1)
    expect(onConfirm).not.toHaveBeenCalled()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(trigger).toHaveFocus())
  })

  it('se cierra con Escape y cancela sin confirmar', async () => {
    const user = userEvent.setup()
    const onCancel = vi.fn()
    const onConfirm = vi.fn()
    render(<DialogHarness onCancel={onCancel} onConfirm={onConfirm} />)

    await user.click(screen.getByRole('button', { name: 'Abrir diálogo' }))
    await user.keyboard('{Escape}')

    expect(onCancel).toHaveBeenCalledTimes(1)
    expect(onConfirm).not.toHaveBeenCalled()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('confirma con la etiqueta personalizada y devuelve el foco al cerrar', async () => {
    const user = userEvent.setup()
    const onConfirm = vi.fn()
    const onCancel = vi.fn()
    render(
      <DialogHarness
        confirmLabel="Desactivar recurso"
        onConfirm={onConfirm}
        onCancel={onCancel}
      />,
    )

    const trigger = screen.getByRole('button', { name: 'Abrir diálogo' })
    await user.click(trigger)
    await user.click(screen.getByRole('button', { name: 'Desactivar recurso' }))

    expect(onConfirm).toHaveBeenCalledTimes(1)
    expect(onCancel).not.toHaveBeenCalled()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(trigger).toHaveFocus())
  })

  it('mantiene el foco atrapado dentro del diálogo con Tab y Shift+Tab', async () => {
    const user = userEvent.setup()
    render(<DialogHarness />)

    await user.click(screen.getByRole('button', { name: 'Abrir diálogo' }))
    const cancelButton = screen.getByRole('button', { name: 'Cancelar' })
    const confirmButton = screen.getByRole('button', { name: 'Confirmar' })

    expect(cancelButton).toHaveFocus()
    await user.tab({ shift: true })
    expect(confirmButton).toHaveFocus()
    await user.tab()
    expect(cancelButton).toHaveFocus()
  })

  it('mientras está ocupado deshabilita acciones e impide cerrar con Escape', async () => {
    const user = userEvent.setup()
    const onConfirm = vi.fn()
    const onCancel = vi.fn()
    render(
      <ConfirmDialog
        open
        busy
        title="Cancelar reserva"
        description="La reserva se cancelará."
        onConfirm={onConfirm}
        onCancel={onCancel}
      />,
    )

    const dialog = screen.getByRole('dialog')
    expect(dialog).toHaveAttribute('aria-busy', 'true')
    expect(screen.getByRole('button', { name: 'Cancelar' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Procesando…' })).toBeDisabled()
    expect(dialog).toHaveFocus()

    await user.keyboard('{Escape}')

    expect(onCancel).not.toHaveBeenCalled()
    expect(onConfirm).not.toHaveBeenCalled()
  })
})

describe('StateFeedback', () => {
  it('renderiza carga como región de estado identificable', () => {
    render(<LoadingState message="Cargando recursos…" />)

    expect(screen.getByRole('status')).toHaveTextContent('Cargando recursos…')
  })

  it('renderiza un estado vacío con mensaje y acción siguiente', async () => {
    const user = userEvent.setup()
    const onAction = vi.fn()
    render(
      <EmptyState
        title="Sin recursos"
        message="Todavía no hay recursos para este filtro."
        action={<button type="button" onClick={onAction}>Crear recurso</button>}
      />,
    )

    expect(screen.getByText('Sin recursos')).toBeInTheDocument()
    expect(screen.getByText('Todavía no hay recursos para este filtro.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Crear recurso' }))
    expect(onAction).toHaveBeenCalledTimes(1)
  })

  it('renderiza un error accesible con reintento opcional', async () => {
    const user = userEvent.setup()
    const onRetry = vi.fn()
    render(
      <ErrorState
        title="No se pudo cargar"
        message="No se pudo conectar con el servicio."
        onRetry={onRetry}
      />,
    )

    expect(screen.getByRole('alert')).toHaveTextContent('No se pudo cargar')
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(onRetry).toHaveBeenCalledTimes(1)
  })

  it('renderiza un estado de no encontrado con acción de salida', () => {
    render(
      <NotFoundState
        title="Recurso no encontrado"
        message="El recurso no existe."
        action={<a href="/resources">Volver al listado</a>}
      />,
    )

    expect(screen.getByText('Recurso no encontrado')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al listado' })).toHaveAttribute(
      'href',
      '/resources',
    )
  })
})

describe('FeedbackBanner', () => {
  it('anuncia éxito con región accesible y permite cerrar el aviso', async () => {
    const user = userEvent.setup()
    const onDismiss = vi.fn()
    render(
      <FeedbackBanner variant="success" title="Operación completada" onDismiss={onDismiss}>
        El recurso se creó correctamente.
      </FeedbackBanner>,
    )

    const banner = screen.getByRole('status')
    expect(banner).toHaveAttribute('aria-live', 'polite')
    expect(banner).toHaveTextContent('El recurso se creó correctamente.')

    await user.click(screen.getByRole('button', { name: 'Cerrar aviso' }))
    expect(onDismiss).toHaveBeenCalledTimes(1)
  })

  it('anuncia errores con role alert y aria-live asertivo', () => {
    render(
      <FeedbackBanner variant="error" title="No se pudo completar">
        El turno ya no está disponible.
      </FeedbackBanner>,
    )

    const banner = screen.getByRole('alert')
    expect(banner).toHaveAttribute('aria-live', 'assertive')
    expect(banner).toHaveTextContent('El turno ya no está disponible.')
  })
})

describe('StatusBadge', () => {
  it('muestra la etiqueta en español con diferenciación semántica y código original', () => {
    render(<StatusBadge label="CONFIRMADA" tone="success" code="CONFIRMED" />)

    const badge = screen.getByText('CONFIRMADA')
    expect(badge).toHaveClass('status-badge', 'status-badge--success')
    expect(badge).toHaveAttribute('data-tone', 'success')
    expect(badge).toHaveAttribute('data-status', 'CONFIRMED')
  })
})

describe('FormField', () => {
  it('asocia etiqueta, obligatoriedad, ayuda y error con atributos accesibles', () => {
    render(
      <FormField
        id="name"
        label="Nombre"
        required
        hint="Máximo 100 caracteres."
        error="El nombre es obligatorio."
      >
        <input />
      </FormField>,
    )

    const input = screen.getByLabelText(/Nombre/)
    expect(input).toHaveAttribute('id', 'name')
    expect(input).toBeRequired()
    expect(input).toHaveAttribute('aria-invalid', 'true')
    expect(input).toHaveAttribute('aria-describedby', 'name-hint name-error')
    expect(screen.getByText('Máximo 100 caracteres.')).toHaveAttribute('id', 'name-hint')
    expect(screen.getByRole('alert')).toHaveTextContent('El nombre es obligatorio.')
  })
})
