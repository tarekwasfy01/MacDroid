# MacDroid Control public submission

This is the public, skills-only variant. It provides installation, build and
diagnostic guidance. It does not expose a hosted MCP server or execute commands
in ChatGPT web. The separate [local toolkit](../macdroid-control/) retains the
stdio MCP and CLI. Direct cloud control would require a supported hosted HTTPS
MCP endpoint, authentication and separate review.

The publisher confirmed Tarek Wasfy, all available countries and no commerce.
The website, support, terms and privacy pages are under docs/macdroid-control.
Review the legal text before submission. No private credentials belong here.

Create the upload ZIP from the repository root

```sh
python3 plugins/macdroid-control-public/package.py --output /tmp/macdroid-control-public-1.3.0.zip
```

The public ZIP contains only the manifest, skills, icon and license.
No local device access, binaries, signing material or app credentials are
bundled. Submit through the OpenAI portal after the Pages URLs are live and
verified. Complete required publisher attestations in the portal.
