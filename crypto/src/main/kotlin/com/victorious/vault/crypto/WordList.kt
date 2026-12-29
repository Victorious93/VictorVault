package com.victorious.vault.crypto

/**
 * Word list for passphrases: 1644 distinct lowercase English words, 3 to 9 letters, written for
 * VictorVault (not copied from another list). Each word adds log2(1644) ≈ 10.7 bits.
 */
object WordList {
    val words: List<String> by lazy {
        RAW.trim().split(Regex("\\s+")).also { check(it.toSet().size == it.size) { "duplicate words" } }
    }

    private const val RAW = """
        abbey able acid acorn acre acrobat act actor adapt admiral adobe adult advent aerial affix after
        again agent agile aging agree ahead aide aim air airbag airline airport aisle ajar alarm album alert
        algae alias alibi alien alike alive alley allow alloy almanac almond aloft alpha alpine alto amber
        amble amigo ample amulet amuse anchor angel anger angle ankh ankle annex anthem antler anvil apex
        apple apricot apron aqua aquarium arbor arcade arch arctic arena argue arise armor army aroma arrive
        arrow art artist ascend ash aside askew aspen asphalt asset astral athlete atlas atom attic audio
        audit august aunt aura autumn avenue avid avocado awake award axis axle azure backpack bacon badge
        badger bagel bait baker bakery balance balcony ballad ballet balloon bamboo banana band bandit banjo
        bank banner bargain barley barn baron barrel basil basin basket batch bath baton bauble bay bazaar
        beach beacon beagle beak beam bean bear beard beaver bed beech beehive beet begin belfry bell belt
        bench berry bicycle bike binder bingo birch bird biscuit bison blade blank blanket blaze blend
        blender blimp blink bliss block bloom blossom blue blueprint bluff blur blush board boat bobcat
        bobsled body boil bolt bonfire bonnet bonus book bookcase boost boot border boss botany bottle
        boulder bounce bow bowl box bracket brain brake bramble branch brass brave bread breeze brick bridge
        brief bright brim brisk brook broom brother brownie brush bubble bucket buckle budget buffalo buggy
        bugle build bulb bulldog bumper bunch bundle bunny burger burrow bush butane butter button buzz
        cabbage cabin cable cactus cadence cadet cafe cage cake calico calm camel camera camp campus canal
        candle candor candy canoe canopy canvas canyon cape caper capital capsule captain car caramel caravan
        carbon card cardinal cargo carousel carpet carrot cart carton cascade cashew cassette castle cat
        catalog caviar cedar ceiling celery cello cement census cereal chain chair chalk chamber channel
        chapel chariot charm chart check cheese chef cherry chess chest chestnut chick chief chime chimney
        chip chipmunk chord chorus chowder cider cinder cinema circle circus citrus city civic clam clamp
        clap clarinet classic clay clean clear clerk cliff climb clinic clip cloak clock cloud clover club
        coach coast coat cobalt cobble cocktail cocoa coconut code coffee coil coin collar column comet
        comfort comic compass compost concert condor cone console cookie copper coral cord core cork corn
        corner cosmic cosmos cottage cotton couch country cousin cove cover cowboy coyote crab cradle craft
        crane crate crater crayon cream credit creek crest crew cricket crisp crop crown cruise crumb crystal
        cube cuckoo cuff cumin cup cupcake curb curious curl curtain curve cushion custard cycle cymbal daisy
        dance dapper dawn debate decimal deck decor decoy deer delta deluxe denim dense depot derby desert
        design desk detail dew dial diamond diary diesel dingo dinner diploma dipper direct dish disk diver
        dock doctor dog dolphin domain dome donkey doodle door dot dough dove dozen draft dragon dragonfly
        drawer dream dress drift drill drink drive drizzle drum duck dumpling dune dusk dust duty dwell
        dynamo eagle earth easel east echo eclipse edge editor eel effort egg eggplant eight elbow elder
        elect elevator elixir elk elm ember emblem emerald empire empty enamel energy engine enjoy enter
        envoy epic equal equip era ermine errand escape espresso essay estate ether even evening evolve exact
        exam exit expert extra fable fabric face factor fair fajita falcon fame family fan fancy farm fashion
        feast feather fence fennel fern ferry festival fiber fiddle field fiesta fig figure film filter finch
        fine finger fire firm fish flag flame flamingo flannel flash flask fleece fleet flicker flint float
        flock flood floor flora flour flower fluent flute focus fog foil folder folk fondue forest forge fork
        form fort forum fossil fountain fox frame freckle fresh fridge friend frisbee frog frost fruit fudge
        fuel funnel fur future gadget galaxy galleon gallery game garage garden gargoyle garlic garnet gate
        gather gauge gazebo gazelle gear gecko gem genre gentle geyser ghost giant gift ginger giraffe
        glacier glad glass glide glimmer globe glove glow glue goat goblet gold golf gondola goose gopher
        gorilla gospel gourd grace grain grand granite granola grape graph grass gravel gravy green grid
        griddle grill grin grip grizzly grove guard guava guest guide guitar gulf gumbo gumdrop gust gym
        habit hall halo hammer hammock hamster hand harbor harmony harp harvest hat hatch haven hawk hay
        hazard hazel head health heart hearth heat hedge hedgehog helmet hemlock hen herb heritage heron
        hexagon highway hiking hill hinge hippo hobby hockey holly honey hood hoof hook hope horizon horn
        hornet horse host hotel hour house hub hull humble humid hummus hunter hurdle hut hymn ice iceberg
        icicle icon idea igloo iguana image impact incense inch index indigo ink inlet input insect inside
        insignia invent iris iron island ivory ivy jackal jacket jade jaguar jam jar jasmine javelin jazz
        jeans jelly jellyfish jersey jester jet jewel jigsaw job jockey jog join joke journal journey judge
        juggler juice jukebox jumbo jump jungle junior jury kale karate kayak keel keen kernel ketchup kettle
        key keyboard kick kid kidney kind king kingdom kiosk kit kitchen kite kitten kiwi knee knife knight
        knit knob knot koala label labyrinth lace lacquer ladder ladle lady lagoon lake lamb lamp lance land
        landmark lane lantern lanyard laptop large lasagna laser latch lattice lava lavender lawn layer leaf
        ledge legacy legend lemon lemonade lens lentil leopard lettuce level lever library lift light lilac
        lily lime limerick linden linen lion lizard llama load loaf lobby lobster local locket lodge loft
        logic loop lotus loud lounge lucky lullaby lumber lunar lunch lyric macaw machine magenta magnet
        magnolia maize major mammoth mandolin mango manor mantle maple marble march margin marigold marina
        market marmot marsh marshal mascot mask mason matrix meadow medal meerkat melody melon member memo
        mentor menu merit mermaid mesa metal meteor method metro middle midnight mild mile milestone milk
        mill mineral minnow mint minute mirror mist mitten mixer moat mocha model modem mole moment mongoose
        monitor monkey monsoon month moon moose morning mortar mosaic moss motel moth motor mound mountain
        mouse muffin mug mural museum music mustang mustard myth nacho nail name napkin narrow narwhal nation
        native nature navy nearby nebula nectar needle nephew nest net never newt nickel night nimble noble
        nod nomad noodle normal north nose note novel nugget number nurse nutmeg oak oasis oat oatmeal
        obelisk object ocean ocelot octave octopus odor odyssey offer office olive omega omelet onion onyx
        opal open opera optic orange orbit orbiter orchard orchid order organ origin oriole otter ounce
        outlet outpost oval oven owl owner oxygen oyster paddle page paint paisley palace palette palm
        pancake panda panel panther papaya paper parade parcel park parrot parsley party pasta pastel pastry
        patch path patio pause peach peacock peak peanut pear pearl pebble pecan pedal pelican pen pencil
        pendant penguin penny pepper perch person pesto petal pewter pheasant piano pickle picnic pier pigeon
        pilgrim pillow pilot pine pink pinnacle pinto pioneer pipe pirate pistachio pitch pivot pixel pizza
        plain planet plank plant plate plateau platypus plaza plenty plum plume pocket poem poet polar pole
        polish polka pond pony pool popcorn poppy porch porcupine port portal poster potato pouch powder
        prairie pretzel primrose prism prize profit prune pudding puffin pulsar pulse pump pumpkin pupil
        puppy purple puzzle pyramid quail quart quartz quasar queen quest quiche quick quiet quill quilt
        quokka quote rabbit raccoon radar radiant radio radish raft rafter rail rain rainbow raisin rake ramp
        ranch random range rapid raptor raven ravioli razor reader realm recipe record redwood reef reel
        reindeer relay relic remedy rhubarb rhythm ribbon rice riddle ridge ring ripple risotto river road
        roadster robin robot rocket rodeo roof rookie room root rope rose rosemary rotor round route rover
        royal ruby rudder rug ruler rumble runway rustic saddle safari saffron saga sage sail salad salmon
        salsa salt salute sample sand sandal sapphire sardine satchel satin sauce saucer sausage scale
        scallop scarf scene scepter scheme school scooter scout screen script sea seal season seed sensor
        sequel sequin serum sesame shadow shamrock shark shelf shell shelter sherbet sheriff shield shine
        ship shirt shoe shore shovel shrimp shrub sierra signal silk silver singer siren sister sitar sketch
        ski skill sky skylark slate sled sleeve sleigh slide slipper slope smile smoke snack snail snake
        sneaker snow soap soccer sock sofa solar soldier sombrero sonar song sorbet sound soup south space
        spark sparrow spatula sphinx spice spider spinach spindle spiral splash sponge spoon sport spring
        sprout spruce square squash squid squirrel stable stadium staff stage stair stamp star starfish
        statue steam steel stem stencil step stereo stick stone stool storm story stove straw stream street
        stripe strudel studio sugar suit summer summit sun sundial sunflower sunset supper surf swamp swan
        sweater swift swing symbol syrup table tablet tackle taco tadpole tailor talent tambour tangerine
        tango tank tape tapestry target tavern taxi tea teacher teacup teapot temple tennis tent thimble
        thistle thunder thyme tiara ticket tide tiger timber tinsel title toast toboggan token tomato tonic
        tool topaz torch tornado tortoise toucan tower town toy track trader trail train tram travel tray
        treasure tree treehouse trellis trend tribe trident trophy trout truck truffle trumpet trunk tuba
        tulip tuna tundra tunnel turkey turnip turquoise turtle tutor tuxedo tweed twig twin ukulele umbrella
        uncle unicorn unicycle union unit upper urban usual utopia vacuum valley valve van vanguard vanilla
        vapor vase vault velvet vendor venture venue veranda verse vessel vest veteran video view villa
        village vine vinyl violet violin visit visor vista vivid vocal voice volcano vortex voyage wafer
        waffle wagon waist walkway walnut walrus wander warbler warm waterfall wave wax wealth weasel weather
        weaver web wedge weekend whale wheat wheel whirlwind whisk whistle widget wildcat willow windmill
        window winter wire wisdom wisteria wizard wolf wombat wonder wood woodland wool word worker world
        wrench wrist writer yacht yak yard yarn year yellow yeti yodel yogurt young zebra zeppelin zero
        zigzag zinc zipper zone zoom zucchini
"""
}
