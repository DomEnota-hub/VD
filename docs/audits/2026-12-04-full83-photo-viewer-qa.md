# Full №83: update native photo acceptance for the ML-style viewer

On 4ef8713, compile, Lint, automated tests and release privacy passed. Native Android reached the actual Downloads picker, PIN, explicit COPY, decoded thumbnail and decoded photo. It failed while waiting for the old inline dimensions caption; the new photo viewer explicitly hides that caption. Job 145149809907 and artifact 15858966557.

Validate the actual decoded image and the three visible viewer actions on the new screen. Validate the original generated file's 960x640 PNG header and keep the original byte hash comparison, secure-window flag and HOME lock requirements. Native QA no longer claims the app presents the dimensions on screen. Decoder source dimensions are covered separately in PrivatePhotosTest. Only the test harness and this audit change. Python syntax checked; native result pending.
