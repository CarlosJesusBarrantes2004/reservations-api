import type { ReactNode } from 'react'
import { Link, NavLink } from 'react-router-dom'

export interface AppLayoutProps {
  children: ReactNode
}

function navLinkClassName({ isActive }: { isActive: boolean }) {
  return `app-nav__link${isActive ? ' app-nav__link--active' : ''}`
}

export function AppLayout({ children }: AppLayoutProps) {
  return (
    <div className="app-shell">
      <a className="skip-link" href="#contenido-principal">
        Saltar al contenido principal
      </a>
      <header className="app-header">
        <div className="app-header__inner">
          <Link className="app-brand" to="/">
            Gestor de Reservas
          </Link>
          <nav className="app-nav" aria-label="Navegación principal">
            <NavLink className={navLinkClassName} to="/" end>
              Inicio
            </NavLink>
            <NavLink className={navLinkClassName} to="/resources">
              Recursos
            </NavLink>
          </nav>
        </div>
      </header>
      <main id="contenido-principal" className="app-main" tabIndex={-1}>
        {children}
      </main>
      <footer className="app-footer">
        <p>Gestión de recursos, disponibilidad y reservas.</p>
      </footer>
    </div>
  )
}
