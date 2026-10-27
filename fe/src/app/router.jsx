import { createBrowserRouter, Navigate } from 'react-router'
import LandingPage from '../pages/landing/LandingPage.jsx'
import AppShell from '../components/layout/AppShell.jsx'
import { FullScreenLoader, GuestOnly, RequireLogin, RequireRole } from './guards.jsx'
import { applySeoTags } from '../lib/seo.js'

/** Route whose page component is code-split and loaded on first navigation. */
const page = (load) => ({ lazy: () => load().then((module) => ({ Component: module.default })) })

export const router = createBrowserRouter([
  {
    // Shown while the first lazy page of a fresh load is downloading
    hydrateFallbackElement: <FullScreenLoader />,
    children: [
      { path: '/', element: <LandingPage /> },
      { path: '/t/:slug', ...page(() => import('../pages/public/TeacherPublicPage.jsx')) },
      { path: '/bang-gia', ...page(() => import('../pages/public/PricingPage.jsx')) },
      { path: '/test/:token', ...page(() => import('../pages/public/TakeTestPage.jsx')) },
      { path: '/pay/:token', ...page(() => import('../pages/public/InvoicePaymentPage.jsx')) },
      { path: '/payment/result', ...page(() => import('../pages/public/PaymentResultPage.jsx')) },
      { path: '/reset-password', ...page(() => import('../pages/auth/ResetPasswordPage.jsx')) },
      {
        element: <GuestOnly />,
        children: [
          { path: '/login', ...page(() => import('../pages/auth/LoginPage.jsx')) },
          { path: '/register', ...page(() => import('../pages/auth/RegisterPage.jsx')) },
          { path: '/forgot-password', ...page(() => import('../pages/auth/ForgotPasswordPage.jsx')) },
        ],
      },
      {
        element: <RequireLogin />,
        children: [
          { path: '/change-password', ...page(() => import('../pages/auth/ChangePasswordPage.jsx')) },
          { path: '/welcome', ...page(() => import('../pages/auth/WelcomePage.jsx')) },
        ],
      },
      {
        element: <RequireRole role="TEACHER" />,
        children: [
          {
            path: '/app',
            element: <AppShell />,
            children: [
              { index: true, ...page(() => import('../pages/teacher/TeacherDashboardPage.jsx')) },
              { path: 'classes', ...page(() => import('../pages/teacher/classes/ClassesPage.jsx')) },
              { path: 'classes/:classId', ...page(() => import('../pages/teacher/classes/ClassDetailPage.jsx')) },
              { path: 'schedule', ...page(() => import('../pages/teacher/schedule/TeacherSchedulePage.jsx')) },
              { path: 'students', ...page(() => import('../pages/teacher/students/StudentsPage.jsx')) },
              { path: 'tests', ...page(() => import('../pages/teacher/tests/TestsPage.jsx')) },
              { path: 'tests/new', ...page(() => import('../pages/teacher/tests/CreateTestPage.jsx')) },
              { path: 'tests/:testId', ...page(() => import('../pages/teacher/tests/TestDetailPage.jsx')) },
              { path: 'question-bank', ...page(() => import('../pages/teacher/question-bank/QuestionBankPage.jsx')) },
              { path: 'materials', ...page(() => import('../pages/teacher/materials/MaterialsPage.jsx')) },
              { path: 'reports', ...page(() => import('../pages/teacher/reports/ReportsPage.jsx')) },
              { path: 'tuition', ...page(() => import('../pages/teacher/tuition/TuitionPage.jsx')) },
              { path: 'billing', ...page(() => import('../pages/teacher/BillingPage.jsx')) },
              { path: 'leads', ...page(() => import('../pages/teacher/LeadsPage.jsx')) },
              {
                path: 'settings',
                ...page(() => import('../pages/teacher/settings/SettingsLayout.jsx')),
                children: [
                  { index: true, element: <Navigate to="profile" replace /> },
                  { path: 'profile', ...page(() => import('../pages/teacher/settings/ProfileSettingsPage.jsx')) },
                  { path: 'payments', ...page(() => import('../pages/teacher/settings/PaymentSettingsPage.jsx')) },
                  { path: 'calendar', ...page(() => import('../pages/teacher/settings/CalendarSettingsPage.jsx')) },
                  { path: 'account', ...page(() => import('../pages/teacher/settings/AccountSettingsPage.jsx')) },
                ],
              },
              { path: 'feedback', ...page(() => import('../pages/shared/FeedbackPage.jsx')) },
              { path: 'history', ...page(() => import('../pages/teacher/AuditLogPage.jsx')) },
            ],
          },
        ],
      },
      {
        element: <RequireRole role="STUDENT" />,
        children: [
          {
            path: '/learn',
            element: <AppShell />,
            children: [
              { index: true, ...page(() => import('../pages/student/StudentOverviewPage.jsx')) },
              { path: 'schedule', ...page(() => import('../pages/student/StudentSchedulePage.jsx')) },
              { path: 'tests', ...page(() => import('../pages/student/StudentTestsPage.jsx')) },
              { path: 'tests/:testId/take', ...page(() => import('../pages/student/StudentTakeTestPage.jsx')) },
              { path: 'grades', ...page(() => import('../pages/student/StudentGradesPage.jsx')) },
              { path: 'tuition', ...page(() => import('../pages/student/StudentTuitionPage.jsx')) },
              { path: 'materials', ...page(() => import('../pages/student/StudentMaterialsPage.jsx')) },
              { path: 'reports', ...page(() => import('../pages/student/StudentReportsPage.jsx')) },
              { path: 'join', ...page(() => import('../pages/student/StudentJoinPage.jsx')) },
              { path: 'profile', ...page(() => import('../pages/student/StudentProfilePage.jsx')) },
              { path: 'feedback', ...page(() => import('../pages/shared/FeedbackPage.jsx')) },
            ],
          },
        ],
      },
      {
        element: <RequireRole role="ADMIN" />,
        children: [
          {
            path: '/admin',
            element: <AppShell />,
            children: [
              { index: true, ...page(() => import('../pages/admin/AdminOverviewPage.jsx')) },
              { path: 'users', ...page(() => import('../pages/admin/AdminUsersPage.jsx')) },
              { path: 'feedback', ...page(() => import('../pages/admin/AdminFeedbackPage.jsx')) },
              { path: 'plans', ...page(() => import('../pages/admin/AdminPlansPage.jsx')) },
              { path: 'payments', ...page(() => import('../pages/admin/AdminPaymentsPage.jsx')) },
              { path: 'payment-settings', ...page(() => import('../pages/admin/AdminPaymentSettingsPage.jsx')) },
              { path: 'cleanup', ...page(() => import('../pages/admin/AdminCleanupPage.jsx')) },
              { path: 'audit', ...page(() => import('../pages/admin/AdminAuditPage.jsx')) },
              { path: 'security', ...page(() => import('../pages/admin/AdminSecurityPage.jsx')) },
            ],
          },
        ],
      },
      { path: '*', ...page(() => import('../pages/public/NotFoundPage.jsx')) },
    ],
  },
])

// Crawlers read the head after the SPA renders, so canonical/robots follow the route
applySeoTags(window.location.pathname)
router.subscribe((state) => applySeoTags(state.location.pathname))
