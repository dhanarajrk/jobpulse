import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import ContactFields from './ContactFields'

const contact = {
  email: 'alex@example.test',
  links: [{ label: 'Portfolio', url: 'https://example.test' }],
}

describe('ContactFields', () => {
  it('adds and removes links with accessible controls', async () => {
    const user = userEvent.setup()
    const onContact = vi.fn()
    render(<ContactFields fullName="Alex" contact={contact} onName={vi.fn()} onContact={onContact} />)

    await user.click(screen.getByRole('button', { name: 'Remove link' }))
    expect(onContact).toHaveBeenLastCalledWith({ ...contact, links: [] })

    await user.click(screen.getByRole('button', { name: 'Add link' }))
    expect(onContact).toHaveBeenLastCalledWith({
      ...contact,
      links: [...contact.links, { label: '', url: '' }],
    })
  })
})
