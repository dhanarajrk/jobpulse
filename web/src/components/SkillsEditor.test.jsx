import { useState } from 'react'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import SkillsEditor from './SkillsEditor'

function Harness() {
  const [skills, setSkills] = useState([])
  return <SkillsEditor skills={skills} onChange={setSkills} />
}

describe('SkillsEditor', () => {
  it('adds and removes a skill', async () => {
    const user = userEvent.setup()
    render(<Harness />)

    await user.type(screen.getByLabelText('Add a skill'), 'React')
    await user.click(screen.getByRole('button', { name: 'Add' }))
    expect(screen.getByText('React')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Remove React' }))
    expect(screen.queryByText('React')).not.toBeInTheDocument()
  })
})
