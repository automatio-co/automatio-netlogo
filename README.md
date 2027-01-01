# Automatio for NetLogo

Asks a question on the web from a model and reports the answer as text, or as a list of rows with the values a model starts from.

A large language model at [automatio.ai](https://automatio.ai) searches the web and writes the answer. It can be wrong: look at the values before you build on them.

```netlogo
extensions [ automatio ]

to setup
  clear-all
  foreach automatio:ask-table "The 12 countries with the most people" [ "country" "population in millions" ] [ row ->
    create-turtles 1 [
      set label item 0 row
      set size sqrt item 1 row / 10
    ]
  ]
  reset-ticks
end
```

**The same question is asked once.** The answer is kept in the file `automatio-answers.json` beside the model, and from then on it comes from there. A model that runs a thousand times in BehaviorSpace asks one question, every run starts from the same values, and whoever gets the model together with the file gets your results without a key.

The demo *Countries from the Web* comes with its answer, so it works before you have an account. Its question took 105 seconds and 55 credits on 1 January 2027:

![Twelve countries as circles: income from left to right, life expectancy from bottom to top, size for the number of people](docs/countries.png)

## Set up

1. In NetLogo 7, open **Tools**, **Extensions**, and install **Automatio**. Or unpack the zip of the [latest release](https://github.com/automatio-co/automatio-netlogo/releases/latest) into a folder `automatio` in the folder `extensions` of NetLogo.
2. Make an API key at automatio.ai under **Integrations**, **API keys**, and switch on agent runs for it. It is free to start: 1,000 credits, no card. Paid plans start at $18 a month.
3. Put the key in a text file with the name `automatio-key.txt` in your home folder, or in the environment variable `AUTOMATIO_API_KEY`. Do not write it in a model: whoever gets the model could spend your credits.

## Primitives

| | |
| --- | --- |
| `automatio:ask` *question* | reports the answer as text, at most 600 characters |
| `automatio:ask-table` *question* *list-of-columns* | reports a list with one list for each row, at most 100 rows, the values in the order of the columns. Numbers are numbers. A value that was not found is an empty string |
| `automatio:credits` | reports what the last answer cost, 0 when it came from the file |
| `automatio:forget` | asks every question once more. The old answer stays in the file until the new one is there |
| `automatio:set-max-questions` *number* | new questions allowed until the model is opened again, 20 unless you change it. It protects your account from a question in `go` |
| `automatio:set-key` *key* | uses another key until the model is closed, for example `automatio:set-key user-input "Your key?"` |

The model waits for a new answer, usually less than a minute and at most five. **Tools**, **Halt** stops the wait. When there is no answer, the primitives raise an error that says why; `carefully` catches it.

A model that has not been saved yet keeps its answers only until it is closed.

Your question and your key go to automatio.ai, nothing else from the model.

## Tested

The [CI](.github/workflows/ci.yml) runs the [test](test/Test.java) and 40 runs of a model in BehaviorSpace, four at a time, in NetLogo 7.0.4 on Linux, and with the same jar files of NetLogo on Windows and macOS. To build it yourself: `bash build.sh path/to/NetLogo/lib/app`, with JDK 17. There are no other libraries in it.

## Licence

MIT
