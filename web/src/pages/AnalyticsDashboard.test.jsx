import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import AnalyticsDashboard from './AnalyticsDashboard'

describe('AnalyticsDashboard', () => {
  it('renders the requested metrics, charts, and transaction statuses', () => {
    const { container } = render(<AnalyticsDashboard />, { wrapper: MemoryRouter })

    expect(screen.getByRole('heading', { name: 'Your business at a glance' })).toBeInTheDocument()
    expect(screen.getByText('$1,482,900')).toBeInTheDocument()
    expect(screen.getByText('12,480')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Revenue Distribution' })).toBeInTheDocument()
    expect(screen.getByRole('img', { name: /monthly revenue bar chart/i })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Recent Transactions' })).toBeInTheDocument()
    expect(screen.getByRole('img', { name: 'Conversion rate 60 percent' })).toBeInTheDocument()
    expect(screen.getAllByText('Completed')).toHaveLength(2)
    expect(screen.getByText('Processing')).toBeInTheDocument()
    expect(container.querySelectorAll('.backdrop-blur-xl')).toHaveLength(2)
    expect(within(screen.getByRole('navigation', { name: 'Main navigation' })).getAllByRole('link')).toHaveLength(5)
  })
})
