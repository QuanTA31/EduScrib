import { useMutation, useQuery } from '@tanstack/react-query'
import { api } from '../../lib/api.js'

// Public PayOS endpoints: the invoice token / checkout ref in the URL is the credential (no login needed)

// Invoice of the public payment page /pay/:token (404 when the link is invalid or the invoice was voided)
export const usePublicInvoice = (token) =>
  useQuery({
    queryKey: ['public', 'invoice-payment', token],
    queryFn: () => api.get(`/public/invoice-payments/${token}`).then((r) => r.data),
    enabled: !!token,
    retry: false,
  })

// PayOS link for the invoice of the token; caller redirects to checkoutUrl
export const usePublicInvoiceCheckout = (token) =>
  useMutation({ mutationFn: () => api.post(`/public/invoice-payments/${token}/payos-checkout`).then((r) => r.data) })

// Result page: the server reconciles with PayOS; polls every 3 s while pending (at most 20 times)
export const useCheckoutStatus = (ref) =>
  useQuery({
    queryKey: ['public', 'checkout', ref],
    queryFn: () => api.get(`/public/payos/checkouts/${ref}`).then((r) => r.data),
    enabled: !!ref,
    retry: false,
    refetchOnWindowFocus: false,
    refetchInterval: (q) => (q.state.data?.status === 'PENDING' && q.state.dataUpdateCount < 20 ? 3000 : false),
  })
