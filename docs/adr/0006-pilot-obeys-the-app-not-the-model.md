# Pilot obeys the app, not the model

Pilot works pages for the user with a language model. Pages contain text written by strangers, and any model can be talked into things by it, so no instruction to the model counts as protection. Every step passes `PilotRules`, which knows what a control is from the page itself: spending, sending, publishing, deleting, agreeing and addresses the user never mentioned need the user's tap, and password, card and code fields are the user's alone. Hidden text is never sent. Nothing works in private tabs.

Each turn sends the goal, the steps so far and the page as it is now, and gets one JSON object back. This costs more words than a running conversation with tools, but every maker's models, and small ones at home, can do it.

ChatGPT is reached with OpenAI's own sign-in for other apps. Anthropic and Google do not allow their subscriptions to be used this way and close accounts for it, so Claude and Gemini take an API key. The sign-in follows [Freedive](https://github.com/LarryWg/freedive) (MIT).
