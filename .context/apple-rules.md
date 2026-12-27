# Apple rules that shaped the app (checked 2026-12-27)

- Uploads must use Xcode 26 / the iOS 26 SDK or later ([requirements](https://developer.apple.com/news/upcoming-requirements/)).
  Xcode 27.3 runs on macOS 26.6+ ([table](https://developer.apple.com/support/xcode/)).
- [Review guidelines](https://developer.apple.com/app-store/review/guidelines/):
  - 2.1: reviewers need a demo account, or a full demo mode approved by Apple beforehand.
  - 1.7: apps for reporting crime must involve law enforcement. Ours only signals the user's panel; say so by the
    panic buttons.
  - 5.1.1: a privacy policy URL is required. 5.2: no DSC trademark in the name or icon.
- Bearer tokens: `Authorization` is on `NSURLRequest`'s reserved list, which applies to schemes URLSession implements
  (use the authentication challenge for Basic). It has no Bearer support, so set the header per request.
  - Evidence: Apple's swift-openapi-generator `auth-client-middleware-example` does this (source read).
    Forum threads 92429 and 89811 say so too (search summaries only; the forum returned 429).
  - URLSession reportedly drops the header on redirects. Not confirmed here yet.
- `NSAllowsLocalNetworking` permits plain HTTP to unqualified names, `.local` names and IP addresses.
- HIG: Liquid Glass belongs to navigation and controls, not content. Never use color alone for status.
  Tab bars navigate; they don't hold actions.
