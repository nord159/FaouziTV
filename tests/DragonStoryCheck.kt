package com.faouzi.tv.data
private fun show(id: Int, title: String, year: Int, lang: String="FR", type: ContentType=ContentType.SERIES) =
    VodItem(type,id,title,null,null,"fictif",0.0,0,"","","","",title=title,yearInt=year,lang=lang)
fun main() {
    val items=listOf(show(1,"Dragon Ball",1986),show(2,"Dragon Ball Z",1989),show(3,"Dragon Ball Z Kai [VF]",2009),
        show(4,"Dragon Ball DAIMA",2024),show(5,"Dragon Ball Super (2015)",2015),show(6,"Dragon Ball GT",1996),
        show(7,"Super Dragon Ball Heroes",2018),show(8,"Dragon Ball Z",1989,"VO"),show(9,"Dragon Ball Z Movie",1990,type=ContentType.MOVIE),
        show(10,"Unrelated",2024),show(11,"Dragon Ball Kai (2009)",2009,"VO"))
    check(DragonStory.series(items.reversed(),listOf("VO","FR")).map { it.id }==listOf(1,3,4,5,6,7))
    check(DragonStory.series(items.filter { it.id !in listOf(2,8) },listOf("FR","VO")).map { it.id }==listOf(1,3,4,5,6,7))
    check(DragonStory.rank("Dragon Ball Z (1989) [VF]")==null)
    check(DragonStory.rank("Dragon Ball Z (Uncut)")==null)
    check(DragonStory.rank("DBZ Kai")==2)
    check(DragonStory.label(items[2])=="Version courte de Dragon Ball Z")
    check(DragonStory.label(items[5])=="Suite alternative")
    check(DragonStory.label(items[6]).contains("hors parcours principal"))
    fun e(s:Int,n:Int)=Episode("s"+s+":"+n,s,n,"","","",null,0)
    val raw=listOf(e(0,1),e(3,10),e(3,9),e(2,10),e(2,2))
    check(DragonStory.orderedEpisodes(raw).map { it.season to it.episodeNum }==listOf(2 to 2,2 to 10,3 to 9,3 to 10,0 to 1))
    println("Chronologie Dragon Ball : Kai reconnu, Z exclu de l’onglet sans changer le catalogue, Daima avant Super, GT/Heroes séparés, épisodes croissants OK.")
}
