import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { getResumeAiStatus, uploadResume } from '../api/client'
import Spinner from '../components/Spinner'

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
    <main className="rise mx-auto grid max-w-6xl gap-10 px-4 py-10 sm:px-6 sm:py-14 lg:grid-cols-2 lg:items-center lg:gap-16 lg:px-8">
      <section>
        <p className="text-sm font-semibold uppercase tracking-[0.16em] text-sky-700">A clearer path to your next role</p>
        <h1 className="mt-4 max-w-xl text-4xl font-semibold leading-tight tracking-tight text-sky-950 sm:text-5xl">
          Find work that fits your experience.
        </h1>
        <p className="mt-5 max-w-lg text-lg leading-8 text-slate-600">
          Start with your resume. We’ll build your profile, then find fresh jobs that match your skills.
        </p>
        <ol aria-label="Your job search steps" className="mt-8 grid max-w-lg grid-cols-3 gap-3">
          {[
            ['01', 'Add resume'],
            ['02', 'Review profile'],
            ['03', 'Explore jobs'],
          ].map(([number, label]) => (
            <li key={number} className="border-t-2 border-sky-200 pt-3 first:border-sky-700">
              <span className="block text-xs font-semibold tracking-wide text-sky-700">{number}</span>
              <span className="mt-1 block text-sm font-medium text-slate-700">{label}</span>
            </li>
          ))}
        </ol>
      </section>

      <section aria-labelledby="upload-title" className="glass-surface rounded-2xl p-5 sm:p-8">
        <p className="text-sm font-semibold text-sky-700">STEP 1 OF 3</p>
        <h2 id="upload-title" className="mt-2 text-2xl font-semibold tracking-tight text-sky-950">
          Start with your resume
        </h2>
        <p className="mt-2 text-sm leading-6 text-slate-600">Upload a PDF or DOCX file to create your profile.</p>

        <button
          type="button"
          disabled={uploading}
          onDragOver={(event) => {
            event.preventDefault()
            setDragging(true)
          }}
          onDragLeave={(event) => {
            if (!event.currentTarget.contains(event.relatedTarget)) setDragging(false)
          }}
          onDrop={drop}
          onClick={() => inputRef.current?.click()}
          aria-describedby="upload-help"
          className={`mt-6 flex min-h-52 w-full cursor-pointer flex-col items-center justify-center rounded-xl border-2 border-dashed p-6 text-center transition-colors duration-200 motion-reduce:transition-none focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-sky-700 disabled:cursor-wait disabled:opacity-70 ${
            dragging ? 'border-sky-700 bg-sky-100' : 'border-sky-200 bg-sky-50/60 hover:border-sky-500 hover:bg-sky-50'
          }`}
        >
          <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" className="size-10 text-sky-700">
            <path d="M12 16V4m0 0L7.5 8.5M12 4l4.5 4.5M5 14.5v4A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5v-4" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
          <span className="mt-3 font-semibold text-sky-900">Choose a file</span>
          <span id="upload-help" className="mt-1 text-sm text-slate-600">or drag and drop your resume here</span>
          <span className="mt-3 text-xs font-medium text-slate-500">PDF or DOCX · 5 MB max</span>
        </button>
        <input
          ref={inputRef}
          type="file"
          accept=".pdf,.docx"
          aria-label="Upload resume file"
          className="hidden"
          onChange={(event) => handleFile(event.target.files?.[0])}
        />

        <p className="mt-4 flex gap-2 text-sm leading-6 text-slate-600">
          <svg aria-hidden="true" viewBox="0 0 20 20" fill="none" className="mt-0.5 size-5 shrink-0 text-sky-700">
            <path d="M10 2.5 3.5 5v4.2c0 4 2.7 6.7 6.5 8.3 3.8-1.6 6.5-4.3 6.5-8.3V5L10 2.5Z" stroke="currentColor" strokeWidth="1.5" strokeLinejoin="round" />
            <path d="m7.5 9.8 1.7 1.7 3.5-3.7" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
          Your file is deleted after its text is extracted.
        </p>

        {uploading && (
          <div className="mt-6" role="status" aria-live="polite">
            <div
              role="progressbar"
              aria-label="Resume upload progress"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={progress}
              className="h-2 w-full overflow-hidden rounded-full bg-sky-100"
            >
              <div className="h-full bg-sky-700 transition-[width] duration-200 motion-reduce:transition-none" style={{ width: `${progress}%` }} />
            </div>
            <ol className="mt-3 space-y-2 text-sm leading-5 text-slate-600">
              <li className="flex items-center gap-2">
                {progress >= 100 ? <span aria-hidden="true">✓</span> : <Spinner className="size-4" />}
                Uploading file… {progress}%
              </li>
              <li className="flex items-center gap-2">
                {progress >= 100 ? <Spinner className="size-4" /> : <span aria-hidden="true">Waiting —</span>}
                Reading PDF/DOCX text on the server (Apache PDFBox / POI)…
              </li>
              <li className="flex items-center gap-2">
                <Spinner className="size-4" />
                {aiStatus?.enabled === false
                  ? 'Parsing with rule-based parser…'
                  : `Parsing with ${aiStatus?.currentProvider || 'AI'}…`}
              </li>
            </ol>
          </div>
        )}

        {error && (
          <p role="alert" className="glass-danger-surface mt-4 rounded-xl p-3 text-sm leading-5 text-red-800">
            {error}
          </p>
        )}
      </section>
    </main>
  )
}
