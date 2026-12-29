package cn.xingan.walk

/** COCO boxes, ImageNet context and a second, independently normalized Open Images head. */
object Campus {
    val additions=setOf("bin","waste","cart","wheelchair","ladder","box","tree","fence","barrel","turnstile",
        "kiosk","bag","scooter","tricycle","basket","cabinet")
    private val established=setOf("person","bicycle","car","motorcycle","bus","truck","dog","cat","potted plant",
        "vase","chair","bench","suitcase","fire hydrant","unknown obstacle","unknown seat","steps","landing",
        "curb","wall","door","bucket","seat")
    private val large=setOf("horse","sheep","cow","train","parking meter","dining table","bed","couch","refrigerator")
    private val loose=setOf("backpack","handbag","bottle","umbrella","frisbee","baseball bat","tennis racket")
    private val carried=loose+setOf("sports ball","bag")
    private val clutter=setOf("cell phone","keyboard","book","laptop","tv","remote","clock","microwave","oven",
        "refrigerator","couch","dining table","bed","train","suitcase","backpack","handbag","screen","handset","blind","shelves")
    private val textures=setOf("cellular telephone","hand-held computer","iPod","monitor","screen","television",
        "desktop computer","laptop","notebook","web site","window shade","window screen","bookcase","book jacket",
        "computer keyboard","typewriter keyboard","accordion","radiator","grille","tile roof","solar dish",
        "chainlink fence","picket fence","plate rack","file","printer","menu","crossword puzzle","upright")
    private val conflicts=setOf("handset","screen","blind","shelves")
    private val map=mapOf(
        "bucket" to "bucket","pot" to "potted plant","vase" to "vase","folding chair" to "seat",
        "rocking chair" to "seat","park bench" to "seat","stone wall" to "wall","sliding door" to "door",
        "ashcan" to "waste","barrow" to "cart","shopping cart" to "cart","basketball" to "sports ball",
        "soccer ball" to "sports ball","tricycle" to "tricycle","motor scooter" to "scooter","moped" to "scooter",
        "chainlink fence" to "fence","picket fence" to "fence","worm fence" to "fence","turnstile" to "turnstile",
        "vending machine" to "kiosk","wardrobe" to "cabinet","barrel" to "barrel","rain barrel" to "barrel",
        "shopping basket" to "basket","crate" to "box","carton" to "box","manhole cover" to "cover",
        "bannister" to "rail","street sign" to "sign","cellular telephone" to "handset","iPod" to "handset",
        "laptop" to "laptop","television" to "tv","computer keyboard" to "keyboard","monitor" to "screen",
        "bookcase" to "shelves","window shade" to "blind","window screen" to "blind","backpack" to "backpack")
    private val learned=mapOf("seat" to "seat","door" to "door","cart" to "cart","wheelchair" to "wheelchair",
        "ladder" to "ladder","box" to "box","waste" to "waste","tree" to "tree","plant" to "potted plant",
        "table" to "dining table","blind" to "blind","shelves" to "shelves","screen" to "screen",
        "handset" to "handset","bag" to "bag")
    fun custom(p:List<Pair<String,Float>>,k:String)=p.firstOrNull{it.first=="walk/$k"}?.second?:0f
    fun conflict(p:List<Pair<String,Float>>):Boolean = p.any{(k,v)->
        (k in textures && v>=.16f) || (k.startsWith("walk/") && k.substringAfter('/') in conflicts && v>=.42f)
    }
    fun obscures(b:Box)=b.kind in clutter
    private fun overlap(a:Box,b:Box):Float{
        val w=minOf(a.r,b.r)-maxOf(a.l,b.l)
        val h=minOf(a.b,b.b)-maxOf(a.t,b.t)
        return w.coerceAtLeast(0f)*h.coerceAtLeast(0f)/maxOf(.0001f,(a.r-a.l)*(a.b-a.t))
    }
    fun canWarn(b:Box):Boolean {
        if(b.kind in established)return true
        val area=(b.r-b.l)*(b.b-b.t)
        return when(b.kind){
            in large -> area>=.015f
            "skateboard","sports ball" -> area>=.004f && b.b>.34f
            in loose -> !b.regional && b.b>=.70f && area>=.012f
            in additions -> b.score>=.6f
            else -> false
        }
    }
    fun merge(objects:List<Box>,stairs:Box?):List<Box>{
        // A small phone at the edge cannot erase an unrelated stairway.
        val hidden=stairs!=null && objects.any{obscures(it) && it.score>=.32f && overlap(stairs,it)>=.30f}
        return Steps.merge(objects.filter{it.accepted},if(hidden)null else stairs)
    }
    fun validSteps(p:List<Pair<String,Float>>,rail:Boolean):Boolean {
        val stairs=custom(p,"stairs")
        if(stairs>=.74f)return true
        if(conflict(p))return false
        if(p.any{(k,v)->k.startsWith("walk/") && k!="walk/stairs" && k!="walk/other" && v>.60f})return false
        return stairs>=.3f || rail
    }
    // Evaluate two different crops before accepting marginal stair evidence.
    fun stairCue(g:IntArray,strict:Box?,center:List<Pair<String,Float>>,full:List<Pair<String,Float>>):Box? {
        val a=custom(center,"stairs")
        val b=custom(full,"stairs")
        val rail=Review.railScore(center)>=.085f || Review.railScore(full)>=.085f
        if(strict!=null){
            if(maxOf(a,b)<.74f && (conflict(center)||conflict(full)))return null
            if(!validSteps(center,rail) && !validSteps(full,rail))return null
            if(!rail && maxOf(a,b)<.74f && minOf(a,b)<.25f)return null
            return strict
        }
        if(maxOf(a,b)<.78f || minOf(a,b)<.27f)return null
        return Steps.oblique(g)
    }
    // Avoid a precise name when similar containers split the learned scores.
    fun containerScore(p:List<Pair<String,Float>>)=custom(p,"box")+custom(p,"waste")
    fun weakContainer(p:List<Pair<String,Float>>):Boolean {
        val score=containerScore(p)
        val bucket=p.any{it.first=="bucket" && it.second>.15f}
        return !bucket && score>=.65f && custom(p,"plant")<.12f
    }
    fun regional(roi:Box,p:List<Pair<String,Float>>):Box? {
        val img=p.firstOrNull{!it.first.startsWith("walk/")}
        val guess=p.firstOrNull{it.first.startsWith("walk/")}
        val name=img?.let{map[it.first]}
        // Different ImageNet types of packing box may split the evidence.
        val crate=p.filter{it.first=="crate" || it.first=="carton"}.sumOf{it.second.toDouble()}
        if(name=="box" && crate>=.34 && custom(p,"box")>=.10f)
            return roi.copy(kind="box",score=crate.toFloat(),regional=true)
        if(name!=null && img.second>=when(name){
            "wall","door","bucket","potted plant","vase"->.34f
            "seat"->.47f
            else ->.63f
        })return roi.copy(kind=name,score=img.second,regional=true)
        if(weakContainer(p) && maxOf(custom(p,"box"),custom(p,"waste"))<.81f){
            return roi.copy(kind="bin",score=containerScore(p).coerceAtMost(1f),regional=true)
        }
        if(guess==null)return null
        val k=learned[guess.first.substringAfter('/')]?:return null
        val limit=when(k){
            "screen","handset","blind","shelves" -> .68f
            "seat","dining table","potted plant","ladder","tree","box" -> .89f
            else -> .81f
        }
        return if(guess.second>=limit)roi.copy(kind=k,score=guess.second,regional=true) else null
    }
    fun unique(candidate:Box,found:List<Box>):Boolean {
        val same=when(candidate.kind){
            "handset","screen","laptop","tv","keyboard" -> setOf("cell phone","laptop","tv","keyboard")
            "cart","wheelchair" -> setOf("bicycle","motorcycle")
            else -> emptySet()
        }
        return found.none{it.family==candidate.family || it.kind in same}
    }
    fun tidy(boxes:List<Box>,photo:Boolean):List<Box>{
        val people=boxes.filter{it.kind=="person"}
        return boxes.filterNot{b->
            !photo && b.kind in carried && people.any{overlap(b,it)>.63f && b.b<it.b-.035f}
        }.sortedWith(compareBy<Box>({!it.inLane},{!it.relevant},{it.zone.ordinal},{it.regional},{-it.score}))
    }
}
