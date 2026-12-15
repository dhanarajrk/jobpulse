import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import UploadPage from './UploadPage'
import { getResumeAiStatus, uploadResume } from '../api/client'

vi.mock('../api/client', () => ({
  getResumeAiStatus: vi.fn(async () => ({ enabled: false })),
  uploadResume: vi.fn(),
}))

describe('UploadPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('lets keyboard users open the file picker', async () => {
    const user = userEvent.setup()
    const inputClick = vi.spyOn(HTMLInputElement.prototype, 'click').mockImplementation(() => {})
    render(<UploadPage />, { wrapper: MemoryRouter })

    const chooseFile = screen.getByRole('button', { name: /choose a file/i })
    await user.tab()
    expect(chooseFile).toHaveFocus()
    await user.keyboard('{Enter}')

    expect(chooseFile.tagName).toBe('BUTTON')
    expect(inputClick).toHaveBeenCalledTimes(1)
    inputClick.mockRestore()
  })

  it('shows an error and skips upload for unsupported files', async () => {
    const { container } = render(<UploadPage />, { wrapper: MemoryRouter })
    const file = new File(['resume'], 'resume.txt', { type: 'text/plain' })

    fireEvent.change(container.querySelector('input[type="file"]'), { target: { files: [file] } })

    expect(await screen.findByRole('alert')).toHaveTextContent('Only PDF and DOCX files are accepted.')
    expect(uploadResume).not.toHaveBeenCalled()
    expect(getResumeAiStatus).toHaveBeenCalled()
  })
})
