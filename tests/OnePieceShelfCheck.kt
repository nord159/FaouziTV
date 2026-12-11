package com.faouzi.tv.data
private fun show(id: Int,title: String,year: Int,lang: String="FR",type: ContentType=ContentType.SERIES) =
    VodItem(type,id,title,null,null,"fictif",0.0,0,"","","","",title=title,yearInt=year,lang=lang)
fun main() {
    val items=listOf(show(1,"One Piece",2023),show(2,"One Piece (1999) [VF]",1999),show(3,"One Piece",1999,"EN"),
        show(4,"The One Piece",0),show(5,"One Piece: Film",1999,type=ContentType.MOVIE),show(6,"One Piecemeal",2023),
        show(7,"One Piece Live Action",2023,"EN"),show(8,"One Piece: autre série",2010))
    check(OnePieceShelf.series(items,listOf("FR","EN")).map { it.id }==listOf(2,1,8,4))
    check(OnePieceShelf.label(items[0])=="Série en prises de vues réelles")
    check(OnePieceShelf.label(items[1])=="Série animée")
    check(OnePieceShelf.rank("One Piece",0)==2)
    val marvel=Marvel("# marvel|Marvel\n2008|Iron Man\n2016|Deadpool")
    check(marvel.isMarvel("Iron Man",2008,false,null))
    check(!marvel.isMarvel("Unrelated",2024,false,"Marvel & DC"))
    println("One Piece : reconnaissance, types, doublons et tri des séries validés ; filtre Marvel historique vérifié.")
}
