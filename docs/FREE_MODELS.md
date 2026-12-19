# Free models without an API key

PhoneUse can use a few public, keyless AI services as a last-resort fallback. They are **off by default** (Settings → Models and providers → Free models).

## Privacy first
These are shared public services. Anything you send can be seen or logged by the operator (AI Horde: by volunteer workers). So PhoneUse:
- never sends screenshots, images or file contents to them,
- never uses them for tasks marked local-only,
- puts them after your own providers in the flow.

## Built-in list (unverified from the build environment)
| Service | Base URL | Notes |
|---|---|---|
| OVHcloud AI Endpoints | `https://oai.endpoints.kepler.ai.cloud.ovh.net/v1` | no key, about 2 requests/min per model per IP; docs say prompts are not stored |
| Kilo Gateway | `https://api.kilo.ai/api/gateway` | free-tagged models, about 200 requests/hour per IP; some routes may log prompts |
| AI Horde | `https://oai.aihorde.net/v1` | key `0000000000`, volunteer workers, slow, prompts visible to workers |

Model ids and limits were taken from public documentation and could not be called from the build environment. Use **Refresh models** and **Send a test** on the Free models page. Services change; that is why the list can be updated online.

## Online list (GitHub gist)
Put a JSON file in a public gist, open **Raw**, and paste the raw URL under *Online list* on the Free models page. PhoneUse fetches it every time it opens (at most once a minute) and merges it over the built-in list. Only `raw.githubusercontent.com` and `gist.githubusercontent.com` are accepted; the file is limited to 300 KB; redirects are refused.

Format: see [free-models.example.json](free-models.example.json).
- `baseUrl` must be https. Entries with a bad URL are skipped and reported.
- `key` can only be a short placeholder such as `unused`. A list can never carry a real credential.
- `discover: true` makes the app also ask the service for its model list.
- `local` lists on-device models (download URLs only from `huggingface.co` or `github.com`).
