const SITE = 'https://eduscrib.id.vn'

/** Routes Google may index; every other route is private, token-gated or a 404. */
const INDEXABLE = new Set(['/', '/bang-gia'])

function headTag(selector, create) {
  let el = document.head.querySelector(selector)
  if (!el) {
    el = create()
    document.head.appendChild(el)
  }
  return el
}

/**
 * Keeps <link rel="canonical"> and <meta name="robots"> in step with the route.
 * index.html ships the landing-page values, so without this every client-side
 * route would keep claiming to be the home page.
 */
export function applySeoTags(pathname) {
  const path = pathname !== '/' && pathname.endsWith('/') ? pathname.slice(0, -1) : pathname
  const indexable = INDEXABLE.has(path)

  const canonical = headTag('link[rel="canonical"]', () => {
    const link = document.createElement('link')
    link.rel = 'canonical'
    return link
  })
  canonical.setAttribute('href', SITE + (indexable ? path : '/'))

  const robots = headTag('meta[name="robots"]', () => {
    const meta = document.createElement('meta')
    meta.name = 'robots'
    return meta
  })
  robots.setAttribute('content', indexable ? 'index, follow, max-image-preview:large' : 'noindex, nofollow')
}
