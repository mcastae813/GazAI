# The list of cars and motorcycles

GazAI comes with a list of models and their pictures. The app never asks Wikidata for it: the scripts here make the
files once, and the app reads them.

    python3 tools/catalog/build.py --work /tmp/gazai-catalog

It needs Python 3.11 or newer and ImageMagick. The first run takes a while because it asks Wikidata, Wikipedia and
Wikimedia Commons politely (three requests at a time, and it waits when they ask it to). Everything it downloads stays
in the work folder, so running it again is quick. Delete that folder to get fresh data, or when you are done.

## What it makes
In `app/src/main/assets/catalog`:
- `models.tsv`: one model per line. Wikidata number (or `x-...` for one added by hand, or a number with a year for a
  picture of certain years), `c` or `m`, brand, name, kind of vehicle, other names, flags (`*` common, `+` picture in the
  app), where Wikimedia keeps the picture, its width and height, the model years on the
  picture, and the years the model was sold when Wikipedia names them
- `credits.tsv`: licence and author of every picture
- `pictures/`: small pictures of the common models

## Where it comes from
- **Models**: [Wikidata](https://www.wikidata.org) (CC0). Left out are concept and racing cars, models from before 1970,
  separate generations, duplicates, and entries that say too little to know what they are. Whether a model is recent
  comes from its Wikipedia categories.
- **Pictures**: [Wikimedia Commons](https://commons.wikimedia.org), only public domain, CC0, CC BY and CC BY-SA. The
  script checks the licence of every file and leaves out any that isn't clearly one of these or doesn't name its author.

## What is kept by hand
- `common.tsv`: models that are common in Panama and Latin America. They come first and their pictures are in the app.
  A model that isn't on Wikidata has a source next to it. Don't add one without a source.
- `brands.tsv`: brands to show, and other spellings of the same brand
- `pictures.tsv`: a better picture than the one on Wikidata, or `-` for none
- `generations.tsv`: very common models that looked different over the years, with a picture for each group of years. The app
  shows the one of the year someone chose

After changing any of these, run the script again, look at the new pictures and commit the files it made.
