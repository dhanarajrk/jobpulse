import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { getResumeAiStatus, uploadResume } from '../api/client'

const MAX_BYTES = 5 * 1024 * 1024
const ALLOWED_EXTENSIONS = ['pdf', 'docx']

function checkFile(file) {
  const extension = file.name.toLowerCase().split('.').pop()
  if (!ALLOWED_EXTENSIONS.includes(extension)) {
    return 'Only PDF and DOCX files are accepted.'
  }
  if (file.size > MAX_BYTES) {
    return 'The file is larger than 5 MB.'
  }
  return null
}

export default function UploadPage() {
  const navigate = useNavigate()
  const inputRef = useRef(null)
  const [dragging, setDragging] = useState(false)
  const [progress, setProgress] = useState(0)
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState('')
  const [aiStatus, setAiStatus] = useState(null)

  useEffect(() => {
    getResumeAiStatus().then(setAiStatus).catch(() => {})
  }, [])
  useEffect(() => {
    if (!uploading) return undefined
    const timer = setInterval(() => {
      getResumeAiStatus().then(setAiStatus).catch(() => {})
    }, 2000)
    return () => clearInterval(timer)
  }, [uploading])

  const handleFile = async (file) => {
    if (!file || uploading) return
    const problem = checkFile(file)
    if (problem) {
      setError(problem)
      return
    }
    setError('')
    setUploading(true)
    setProgress(0)
    try {
      const result = await uploadResume(file, setProgress)
      navigate(`/profiles/${result.profileId}`, { replace: true, state: { parsedBy: result.parsedBy } })
    } catch (e) {
      setError(e.message)
    } finally {
      setUploading(false)
    }
  }

  const drop = (event) => {
    event.preventDefault()
    setDragging(false)
    handleFile(event.dataTransfer.files?.[0])
  }

  return (
    <main className="mx-auto max-w-xl p-8">
      <h1 className="mb-1 text-2xl font-semibold">Upload your resume</h1>
      <p className="mb-6 text-slate-600">PDF or DOCX, up to 5 MB. Parsed once, then deleted.</p>

      <div
        onDragOver={(e) => {
          e.preventDefault()
          setDragging(true)
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={drop}
        onClick={() => inputRef.current?.click()}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => e.key === 'Enter' && inputRef.current?.click()}
        className={`cursor-pointer rounded-xl border-2 border-dashed p-10 text-center transition ${
          dragging ? 'border-slate-800 bg-slate-100' : 'border-slate-300 bg-white'
        }`}
      >
        <p className="font-medium">Drag and drop a resume here</p>
        <p className="text-sm text-slate-500">or click to choose a file</p>
        <input
          ref={inputRef}
          type="file"
          accept=".pdf,.docx"
          className="hidden"
          onClick={(e) => e.stopPropagation()}
          onChange={(e) => handleFile(e.target.files?.[0])}
        />
      </div>

      {uploading && (
        <div className="mt-4" role="status">
          <div className="h-2 w-full overflow-hidden rounded bg-slate-200">
            <div className="h-full bg-slate-800 transition-all" style={{ width: `${progress}%` }} />
          </div>
          <ol className="mt-2 list-disc space-y-1 pl-5 text-sm text-slate-600">
            <li>{progress >= 100 ? '✓' : '…'} Uploading file… {progress}%</li>
            <li>{progress >= 100 ? '…' : 'Waiting —'} Reading PDF/DOCX text on the server (Apache PDFBox / POI)…</li>
            <li>
              {aiStatus?.enabled === false
                ? 'Parsing with rule-based parser…'
                : `Parsing with ${aiStatus?.currentProvider || 'AI'}…`}
            </li>
          </ol>
        </div>
      )}

      {error && (
        <p role="alert" className="mt-4 rounded border border-red-200 bg-red-50 p-3 text-sm text-red-700">
          {error}
        </p>
      )}
    </main>
  )
}
