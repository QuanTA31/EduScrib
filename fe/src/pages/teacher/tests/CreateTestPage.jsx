import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { ArrowLeft, ArrowRight, ChevronRight, ClipboardCheck, FileCheck2, Library, ListChecks, Save, Send, Settings2 } from 'lucide-react'
import Button from '../../../components/ui/Button.jsx'
import Stepper from '../../../components/ui/Stepper.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import TestSettingsFields from '../../../features/teacher/components/tests/TestSettingsFields.jsx'
import { testDefaults, testSettingsBody } from '../../../features/teacher/components/tests/testSettings.js'
import QuestionPicker from '../../../features/teacher/components/tests/QuestionPicker.jsx'
import PaperEditor, { PaperSummary } from '../../../features/teacher/components/tests/PaperEditor.jsx'
import { distribute, paperBody, ruleRows, rulesBody, useTestPaper } from '../../../features/teacher/components/tests/useTestPaper.js'
import { useQuestions, useSaveTest } from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import { points } from '../../../lib/format.js'

const STEPS = [
  { label: 'Thông tin bài thi', hint: 'Tên, lớp, thời gian' },
  { label: 'Chọn câu hỏi', hint: 'Từ ngân hàng đề' },
  { label: 'Xem lại đề & điểm', hint: 'Thứ tự, điểm từng câu' },
]

/** Three-step test wizard: settings → questions from the bank → paper review with points → save draft or publish. */
function Wizard({ initialQuestions }) {
  const navigate = useNavigate()
  const save = useSaveTest()
  const [step, setStep] = useState(0)
  const [classIds, setClassIds] = useState([])
  const [rules, setRules] = useState(() => ruleRows())
  const shares = distribute(initialQuestions.length)
  const paper = useTestPaper(initialQuestions.map((question, i) => ({ question, points: shares[i] })))
  const { register, handleSubmit, formState, getValues, watch } = useForm({ defaultValues: testDefaults() })
  const toggleClass = (id) => setClassIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]))

  const submit = (publish) =>
    save.mutate(
      { ...testSettingsBody(getValues(), classIds), questions: paperBody(paper.items), rules: rulesBody(rules), publish },
      {
        onSuccess: (saved) => {
          toast.success(publish ? 'Đã tạo và phát hành bài thi' : 'Đã lưu bài thi nháp')
          navigate(`/app/tests/${saved.summary.id}`)
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  const next = () => (step === 0 ? handleSubmit(() => setStep(1))() : setStep(step + 1))

  return (
    <>
      <nav aria-label="Đường dẫn" className="mb-4 flex flex-wrap items-center gap-2 text-sm text-ink-muted">
        <Link to="/app/tests" className="inline-flex min-h-11 items-center gap-1.5 hover:text-primary md:min-h-0">
          <ClipboardCheck className="size-4" strokeWidth={1.75} /> Bài kiểm tra & đề thi
        </Link>
        <ChevronRight className="size-4" strokeWidth={1.75} />
        <span className="font-semibold text-ink">Tạo bài thi mới</span>
      </nav>
      <Reveal variant="app" className="surface mb-5 rounded-3xl p-5 md:p-6">
        <h1 className="text-[1.625rem] leading-tight font-extrabold tracking-tight text-ink md:text-[2rem]">Tạo bài thi mới</h1>
        <p className="mt-1 text-sm text-ink-muted">Bài thi lấy câu hỏi trắc nghiệm từ ngân hàng đề của bạn và được chấm tự động theo đáp án đúng.</p>
        <Stepper className="mt-5" steps={STEPS} current={step} onStep={setStep} />
      </Reveal>

      <Reveal variant="app" key={step}>
        {step === 0 && (
          <Card>
            <CardHeader title="Thông tin bài thi" icon={Settings2} subtitle="Có thể sửa lại sau trong Cài đặt bài thi" />
            <CardBody>
              <form noValidate onSubmit={(e) => (e.preventDefault(), next())}>
                <TestSettingsFields register={register} watch={watch} errors={formState.errors} classIds={classIds} onToggleClass={toggleClass} />
              </form>
            </CardBody>
          </Card>
        )}
        {step === 1 && (
          <div className="grid grid-cols-1 gap-5 xl:grid-cols-[minmax(0,1fr)_20rem]">
            <Card className="min-w-0">
              <CardHeader title="Chọn câu hỏi" icon={Library} subtitle="Từ các phân vùng của ngân hàng đề" />
              <CardBody>
                <QuestionPicker paper={paper} rules={rules} setRules={setRules} />
              </CardBody>
            </Card>
            <Card className="self-start xl:sticky xl:top-20">
              <CardHeader title={`Đề đang có ${paper.items.length} câu`} icon={ListChecks} subtitle={`Tổng ${points(paper.total)} điểm`} />
              <CardBody>
                {paper.items.length === 0 ? (
                  <p className="text-sm text-ink-muted">Chưa chọn câu nào.</p>
                ) : (
                  <ol className="flex max-h-80 flex-col gap-1.5 overflow-y-auto text-sm">
                    {paper.items.map((item, i) => (
                      <li key={item.question.id} className="flex items-start gap-2 rounded-xl bg-[#f1f5f9] px-3 py-2">
                        <span className="shrink-0 font-bold text-primary">{i + 1}.</span>
                        <span className="line-clamp-2 min-w-0 flex-1">{item.question.content}</span>
                        <button
                          type="button"
                          className="-my-1 -mr-1 inline-flex size-9 shrink-0 items-center justify-center rounded-full text-ink-muted hover:bg-danger/10 hover:text-danger"
                          aria-label={`Bỏ câu ${i + 1}`}
                          onClick={() => paper.remove(item.question.id)}
                        >
                          ×
                        </button>
                      </li>
                    ))}
                  </ol>
                )}
                {paper.missingAnswers > 0 && (
                  <p className="mt-3 text-xs font-semibold text-accent-strong">{paper.missingAnswers} câu thiếu đáp án: chỉ lưu nháp được.</p>
                )}
              </CardBody>
            </Card>
          </div>
        )}
        {step === 2 && (
          <Card>
            <CardHeader title={getValues('title') || 'Đề thi'} icon={FileCheck2} subtitle="Học viên thấy đề như dưới đây (không có đáp án)." />
            <CardBody className="flex flex-col gap-4">
              <PaperSummary paper={paper} editable />
              <PaperEditor
                paper={paper}
                emptyAction={
                  <Button size="sm" onClick={() => setStep(1)}>
                    Chọn câu hỏi
                  </Button>
                }
              />
            </CardBody>
          </Card>
        )}
      </Reveal>

      <div className="sticky bottom-0 z-10 -mx-4 mt-5 flex flex-col gap-2 border-t border-line bg-app/95 px-4 py-3 backdrop-blur sm:flex-row sm:items-center sm:justify-between md:mx-0 md:rounded-2xl md:border md:bg-paper md:px-5">
        <Button variant="secondary" onClick={() => (step === 0 ? navigate('/app/tests') : setStep(step - 1))}>
          <ArrowLeft className="size-4" strokeWidth={2} /> {step === 0 ? 'Huỷ' : 'Quay lại'}
        </Button>
        {step < 2 ? (
          <Button onClick={next} disabled={step === 1 && !paper.items.length}>
            {step === 0 ? 'Tiếp: chọn câu hỏi' : `Tiếp: xem lại đề (${paper.items.length} câu)`} <ArrowRight className="size-4" strokeWidth={2} />
          </Button>
        ) : (
          <div className="flex flex-col gap-2 sm:flex-row">
            <Button variant="secondary" onClick={() => submit(false)} disabled={save.isPending || paper.invalidPoints}>
              <Save className="size-4" strokeWidth={2} /> Lưu nháp
            </Button>
            <Button
              onClick={() => submit(true)}
              disabled={save.isPending || !paper.items.length || paper.missingAnswers > 0 || paper.invalidPoints}
            >
              <Send className="size-4" strokeWidth={2} /> Lưu & phát hành
            </Button>
          </div>
        )}
      </div>
    </>
  )
}

/** Route /app/tests/new; questions chosen in the bank ("Tạo bài thi từ các câu này") arrive in the router state. */
export default function CreateTestPage() {
  const { state } = useLocation()
  const presetIds = state?.questionIds ?? []
  const questions = useQuestions({}, presetIds.length > 0)
  if (!presetIds.length) return <Wizard initialQuestions={[]} />
  return (
    <QueryState query={questions}>
      {(list) => <Wizard initialQuestions={presetIds.map((id) => list.find((q) => q.id === id)).filter(Boolean)} />}
    </QueryState>
  )
}
