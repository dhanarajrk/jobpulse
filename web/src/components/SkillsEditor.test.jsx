import { useState } from 'react'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import SkillsEditor from './SkillsEditor'

function Harness({ initialSkills = [] }) {
  const [skills, setSkills] = useState(initialSkills)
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

  it('edits a skill level from its popover', async () => {
    const user = userEvent.setup()
    render(<Harness initialSkills={[{ name: 'React', level: 'beginner' }]} />)

    await user.click(screen.getByLabelText('Change level for React'))
    await user.selectOptions(screen.getByLabelText('Level for React'), 'advanced')
    expect(screen.getByLabelText('Change level for React')).toHaveTextContent('advanced')
  })
})
